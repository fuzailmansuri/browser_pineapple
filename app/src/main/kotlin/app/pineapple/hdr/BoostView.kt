package app.pineapple.hdr

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import javax.microedition.khronos.opengles.GL10

/** Draws ordinary video onto an HDR10 surface with highlights raised above normal white, one shader pass a frame. */
@SuppressLint("ViewConstructor")
class BoostView(context: Context, private val peak: Float, private val onSurface: (Surface?) -> Unit) : GLSurfaceView(context) {
    private var input: Surface? = null

    init {
        setEGLContextClientVersion(3)
        holder.setFormat(PixelFormat.RGBA_1010102)
        setEGLConfigChooser { egl, display -> config(egl, display) ?: throw IllegalStateException("No 10-bit display format") }
        setEGLWindowSurfaceFactory(object : EGLWindowSurfaceFactory {
            override fun createWindowSurface(egl: EGL10, display: EGLDisplay, config: EGLConfig, window: Any): EGLSurface? =
                egl.eglCreateWindowSurface(display, config, window, intArrayOf(COLORSPACE, BT2020_PQ, EGL10.EGL_NONE))
            override fun destroySurface(egl: EGL10, display: EGLDisplay, surface: EGLSurface) { egl.eglDestroySurface(display, surface) }
        })
        setRenderer(Renderer(context.assets.open("boost.frag").bufferedReader().use { it.readText() }))
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun release() { onSurface(null); onPause(); input?.release(); input = null }

    private inner class Renderer(private val fragment: String) : GLSurfaceView.Renderer {
        private val matrix = FloatArray(16)
        private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).apply { position(0) }
        private var texture: SurfaceTexture? = null
        private var program = 0
        private var width = 1
        private var height = 1

        override fun onSurfaceCreated(gl: GL10?, c: EGLConfig?) {
            program = GLES30.glCreateProgram()
            for ((type, code) in listOf(GLES30.GL_VERTEX_SHADER to VERTEX, GLES30.GL_FRAGMENT_SHADER to fragment)) {
                val s = GLES30.glCreateShader(type)
                GLES30.glShaderSource(s, code); GLES30.glCompileShader(s); GLES30.glAttachShader(program, s)
            }
            GLES30.glLinkProgram(program)
            val name = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, name)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            texture?.release()
            val t = SurfaceTexture(name).also { texture = it }
            t.setOnFrameAvailableListener { requestRender() }
            post { if (isAttachedToWindow) { input?.release(); input = Surface(t).also(onSurface) } }
        }

        override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { width = w; height = h; GLES30.glViewport(0, 0, w, h) }

        override fun onDrawFrame(gl: GL10?) {
            val t = texture ?: return
            t.updateTexImage()
            t.getTransformMatrix(matrix)
            GLES30.glUseProgram(program)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "matrix"), 1, false, matrix, 0)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "peak"), peak)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "texel"), 1f / width, 1f / height)
            val at = GLES30.glGetAttribLocation(program, "at")
            GLES30.glEnableVertexAttribArray(at)
            GLES30.glVertexAttribPointer(at, 2, GLES30.GL_FLOAT, false, 0, quad)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
    }

    companion object {
        private const val COLORSPACE = 0x309D
        private const val BT2020_PQ = 0x3340
        private const val VERTEX = "#version 300 es\nin vec2 at;uniform mat4 matrix;out vec2 uv;void main(){uv=(matrix*vec4(at*0.5+0.5,0.0,1.0)).xy;gl_Position=vec4(at,0.0,1.0);}"

        private fun config(egl: EGL10, display: EGLDisplay): EGLConfig? {
            val found = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val want = intArrayOf(EGL10.EGL_RED_SIZE, 10, EGL10.EGL_GREEN_SIZE, 10, EGL10.EGL_BLUE_SIZE, 10, EGL10.EGL_ALPHA_SIZE, 2, EGL10.EGL_RENDERABLE_TYPE, 0x40, EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT, EGL10.EGL_NONE)
            return if (egl.eglChooseConfig(display, want, found, 1, count) && count[0] > 0) found[0] else null
        }

        /** Whether the graphics driver can draw HDR10. */
        val supported: Boolean by lazy {
            runCatching {
                val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                EGL14.eglInitialize(d, IntArray(1), 0, IntArray(1), 0)
                val count = IntArray(1)
                val tenBit = intArrayOf(EGL14.EGL_RED_SIZE, 10, EGL14.EGL_GREEN_SIZE, 10, EGL14.EGL_BLUE_SIZE, 10, EGL14.EGL_ALPHA_SIZE, 2, EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE)
                "EGL_EXT_gl_colorspace_bt2020_pq" in EGL14.eglQueryString(d, EGL14.EGL_EXTENSIONS).orEmpty() &&
                    EGL14.eglChooseConfig(d, tenBit, 0, arrayOfNulls(1), 0, 1, count, 0) && count[0] > 0
            }.getOrDefault(false)
        }
    }
}
