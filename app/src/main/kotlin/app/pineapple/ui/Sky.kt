package app.pineapple.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ShaderBrush
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize

// Like the Gemini app for Android, in our own drawing: a plain page, with one glow at its foot that comes to the finger and goes home.

/** A light in the sky: where its middle is and how far it reaches, in parts of the page, its color, and how strong it is. */
internal class Glow(val x: Float, val y: Float, val wide: Float, val tall: Float, val color: Long, val strength: Float)
private val DAY = listOf(
    Glow(.5f, .84f, 1f, .2f, 0xFFF0BF, .55f), Glow(1.02f, 1.03f, .7f, .2f, 0xFFD773, .7f), Glow(0f, 1.03f, .7f, .2f, 0xFFE07A, .75f), Glow(.5f, 1.06f, .9f, .2f, 0xFFCB3D, .85f),
)
private val NIGHT = listOf(
    Glow(0f, 1.02f, .7f, .22f, 0x8A5A00, .6f), Glow(1.02f, 1.02f, .7f, .24f, 0x7A4300, .65f), Glow(.5f, 1.05f, .85f, .22f, 0xA87200, .7f),
)

/** Soft lights over a quiet ground. They gather around a finger, follow it, and drift home when it is gone. Drawn small and stretched, so a moving sky costs about as much as a photo. */
internal class Lights(private val glows: List<Glow>, private val top: Long, private val foot: Long, private val w: Int, private val h: Int, private val until: Float = 9f) {
    private val n = glows.size
    private val x = FloatArray(n) { glows[it].x }; private val y = FloatArray(n) { glows[it].y }; private val vx = FloatArray(n); private val vy = FloatArray(n)
    // Three pictures in turn: the screen may still be reading the last one.
    private val pictures = Array(3) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }; private var turn = 0
    val picture get() = pictures[turn]
    private var fx = 0f; private var fy = 0f; private var held = false; private var until0 = 0L; private var last = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG); private val move = Matrix(); private val shades = glows.map { shade(it.color.toInt(), it.strength) }
    private val ground = LinearGradient(0f, 0f, 0f, h.toFloat(), solid(top), solid(foot), Shader.TileMode.CLAMP)
    private val hem = if (until > 1f) null else LinearGradient(0f, h * (until - .3f), 0f, h * until, intArrayOf(foot.toInt(), solid(foot) and 0x7FFFFFFF, solid(foot)), null, Shader.TileMode.CLAMP)
    var moving = false; private set

    init { paint() }
    private fun solid(c: Long) = c.toInt() or (255 shl 24)

    /** A finger is at this part of the page. With [ms] it lets go by itself. */
    fun hold(atX: Float, atY: Float, ms: Long = 0) { if (held && atX == fx && atY == fy && ms == 0L) return; fx = atX; fy = atY; held = true; until0 = if (ms > 0) SystemClock.uptimeMillis() + ms else 0; moving = true }
    fun release() { if (held) { held = false; moving = true } }
    /** A push that all of them feel. */
    fun push(dx: Float, dy: Float) { held = false; for (i in 0 until n) { vx[i] += dx * (.7f + .1f * i); vy[i] += dy * (.7f + .1f * i) }; moving = true }
    /** Away from where the finger was. */
    fun scatter() { held = false; for (i in 0 until n) { vx[i] += (x[i] - fx) * 2.2f; vy[i] += (y[i] - fy) * 2.2f }; moving = true }
    /** They come up from the bottom and spread, once, when it opens. */
    fun rise() { for (i in 0 until n) { x[i] = .5f; y[i] = 1.1f }; moving = true; paint() }

    /** One frame at [nanos]. Asking twice for the same frame does nothing. */
    fun step(nanos: Long) {
        if (!moving) return
        if (last == 0L || nanos < last) { last = nanos; return }
        val dt = ((nanos - last) / 1e9f).coerceAtMost(.032f); if (dt == 0f) return; last = nanos
        if (held && until0 > 0 && SystemClock.uptimeMillis() > until0) held = false
        var calm = true
        for (i in 0 until n) { val g = glows[i]
            var tx = g.x; var ty = g.y
            if (held) { val dx = fx - g.x; val dy = fy - g.y; val pull = .42f + .36f * exp(-(dx * dx + dy * dy) / .3f); tx += dx * pull; ty += dy * pull }
            // Each has its own weight, so they arrive one after the other. The way home is slower than the way to the finger.
            val k = (if (held) 46f else 15f) * (.65f + .14f * i); val c = 1.25f * sqrt(k)
            vx[i] += ((tx - x[i]) * k - vx[i] * c) * dt; vy[i] += ((ty - y[i]) * k - vy[i] * c) * dt; x[i] += vx[i] * dt; y[i] += vy[i] * dt
            if (abs(tx - x[i]) + abs(ty - y[i]) > .003f || abs(vx[i]) + abs(vy[i]) > .012f) calm = false
        }
        if (calm && !(held && until0 > 0)) { moving = false; last = 0 }
        turn = (turn + 1) % 3; paint()
    }

    private fun paint() {
        val c = Canvas(pictures[turn]); val all = RectF(0f, 0f, w.toFloat(), h.toFloat())
        paint.shader = ground; c.drawRect(all, paint)
        for (i in 0 until n) { val g = glows[i]; move.setScale(g.wide * w * FAR, g.tall * h * FAR); move.postTranslate(x[i] * w, y[i] * h); shades[i].setLocalMatrix(move); paint.shader = shades[i]; c.drawRect(all, paint) }
        hem?.let { paint.shader = it; c.drawRect(all, paint) }
        paint.shader = null
    }
    /** Falls off like real light, so nothing shows where one ends. */
    private fun shade(color: Int, strength: Float) = RadialGradient(0f, 0f, 1f, IntArray(13) { val r = it / 12f * FAR; val a = strength * exp(-1.9f * r * r); color and 0xFFFFFF or ((if (it == 12) 0 else (a * 255 + .5f).toInt()) shl 24) }, null, Shader.TileMode.CLAMP)
    private companion object { const val FAR = 1.7f }
}

/** The sky of the whole app: every page shows the same one, so the lights stay where they are when a page changes. */
private class Living(glows: List<Glow>, top: Long, foot: Long) {
    val lights = Lights(glows, top, foot, 60, 108); private val seen = HashMap<Bitmap, ImageBitmap>()
    var frame by mutableIntStateOf(0); var awake by mutableStateOf(false); private var risen = false
    val image get() = lights.picture.let { b -> seen.getOrPut(b) { b.asImageBitmap() } }
    fun wake() { awake = lights.moving }
    fun rise() { if (!risen) { risen = true; lights.rise(); wake() } }
}
private val day by lazy { Living(DAY, 0xFFFFFF, 0xFFFFFF) }
private val night by lazy { Living(NIGHT, 0x000000, 0x000000) }

private var dotted: Triple<Any, Any, Boolean>? = null; private var dotting: ShaderBrush? = null
/** Fine dots that show where the light is. They also keep it from showing steps. Made once for a size. */
private fun dots(size: Size, density: Float, dark: Boolean): ShaderBrush {
    val key = Triple(size, density, dark); dotting?.let { if (dotted == key) return it }
    val step = (5 * density).toInt().coerceAtLeast(3); val tile = Bitmap.createBitmap(step, step, Bitmap.Config.ARGB_8888)
    Canvas(tile).drawCircle(step / 2f, step / 2f, .62f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) 0x6EFFD35C else 0x8CFFFFFF.toInt() })
    val where = LinearGradient(0f, size.height * .74f, 0f, size.height * .97f, 0, -1, Shader.TileMode.CLAMP)
    return ShaderBrush(android.graphics.ComposeShader(android.graphics.BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT), where, android.graphics.PorterDuff.Mode.DST_IN)).also { dotted = key; dotting = it }
}

/** One small picture stretched over the page, as cheap to show as any photo. */
fun DrawScope.paintSky(dark: Boolean) { val sky = if (dark) night else day; sky.frame; drawImage(sky.image, dstSize = IntSize(size.width.toInt() + 1, size.height.toInt() + 1), filterQuality = FilterQuality.High); drawRect(dots(size, density, dark)) }

/** The lights follow a finger on this. It takes no touch away from what lies on it, and draws only while something moves. */
@Composable
fun Modifier.stirs(on: Boolean = true): Modifier {
    val s = MaterialTheme.colorScheme
    if (!on || !s.sky || !Feel.light || !android.animation.ValueAnimator.areAnimatorsEnabled()) return this
    val sky = if (s.skyNight) night else day
    LaunchedEffect(sky) { sky.rise() }
    LaunchedEffect(sky, sky.awake) { while (sky.awake) withFrameNanos { sky.lights.step(it); sky.frame++; sky.wake() } }
    return pointerInput(sky) { awaitPointerEventScope {
        try { while (true) { val finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed }
            if (finger == null) sky.lights.release() else sky.lights.hold(finger.position.x / size.width.coerceAtLeast(1), finger.position.y / size.height.coerceAtLeast(1))
            sky.wake() } } finally { sky.lights.release(); sky.wake() }
    } }
}

/** Whether this is the sky by day or by night, and not one of the plain colors. */
val ColorScheme.skyDay get() = background == SkyDay.background
val ColorScheme.skyNight get() = background == SkyNight.background
val ColorScheme.sky get() = skyDay || skyNight

/** What a whole page is painted with. */
@Composable
fun Modifier.page(): Modifier { val s = MaterialTheme.colorScheme; val frame = LocalFrame.current; return stirs().drawBehind { if (s.sky) paintSky(s.skyNight) else drawRect(frame.value) } }

/** What a card is made of. */
@Composable
fun Modifier.card(shape: Shape, on: Boolean = false): Modifier {
    val s = MaterialTheme.colorScheme
    return background(if (on) s.tertiaryContainer else s.surfaceContainerLow, shape)
}
