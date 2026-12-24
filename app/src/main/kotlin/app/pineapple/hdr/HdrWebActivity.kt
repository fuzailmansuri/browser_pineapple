package app.pineapple.hdr

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Half
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.PermissionRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.pineapple.core.AdHosts
import app.pineapple.core.HdrStatus
import app.pineapple.ui.IconButton
import app.pineapple.ui.TextButton
import app.pineapple.ui.PineappleTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.ShortBuffer
import kotlin.coroutines.resume

/**
 * Shows a page in Android's own Chromium engine with the window in HDR mode, since the main engine does not output HDR.
 * It keeps its own sign-ins, apart from the main engine's.
 */
class HdrWebActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var full by mutableStateOf<View?>(null)
    private var status by mutableStateOf(HdrStatus(false))
    private var on by mutableStateOf(true)
    private var time = 0
    private var script: ScriptHandler? = null
    private val probeScript by lazy { asset("hdr-probe.js") }
    private var leaveFull: WebChromeClient.CustomViewCallback? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        val url = intent.getStringExtra("url")?.takeIf(::isWeb) ?: return finish()
        window.colorMode = ActivityInfo.COLOR_MODE_HDR
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !isWeb(request.url.toString())
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    if (!request.isForMainFrame && AdHosts.blocks(request.url.host.orEmpty())) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) { leaveFull = callback; full = view; bars(false) }
                /** Copy-protected video only; camera and microphone stay refused. */
                override fun onPermissionRequest(request: PermissionRequest) =
                    if (request.resources.all { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }) request.grant(request.resources) else request.deny()
                override fun onHideCustomView() { full = null; leaveFull = null; bars(true) }
            }
        }
        unlock(true)
        web.loadUrl(url)
        onBackPressedDispatcher.addCallback(this) { if (full != null) leaveFull?.onCustomViewHidden() else if (web.canGoBack()) web.goBack() else finish() }
        setContent { PineappleTheme(0, dark = true) { Screen() } }
    }

    @Composable
    private fun Screen() = Box(Modifier.fillMaxSize().background(Color.Black)) {
        LaunchedEffect(Unit) { while (true) { probe(); delay(1500) } }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            AndroidView({ web }, Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(status.headline, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(status.detail + ". WebView " + version(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (status.screen) TextButton(::compare) { Text(if (on) "Turn off" else "Turn on") }
                IconButton(::finish) { Icon(Icons.Default.Close, "Close HDR view") }
            }
        }
        full?.let { v ->
            AndroidView({ FrameLayout(it).apply { (v.parent as? ViewGroup)?.removeView(v); addView(v, FrameLayout.LayoutParams(-1, -1)) } }, Modifier.fillMaxSize().background(Color.Black), onRelease = { it.removeAllViews() })
        }
    }

    /** Asks the screen, the engine, the video and the window's own pixels separately, so a missing link shows up as itself. */
    private suspend fun probe() {
        val screen = display ?: return
        val headroom = if (Build.VERSION.SDK_INT >= 34 && screen.isHdrSdrRatioAvailable) screen.hdrSdrRatio else null
        val r = suspendCancellableCoroutine { c -> web.evaluateJavascript(probeScript) { c.resume(runCatching { JSONObject(it) }.getOrDefault(JSONObject())) } }
        fun flag(k: String) = if (r.isNull(k)) null else r.optBoolean(k)
        fun text(k: String) = if (r.isNull(k)) null else r.optString(k)
        time = r.optInt("time")
        status = HdrStatus(screen.isHdr, on, flag("page"), flag("decodes"), flag("offered"), text("stream"), text("size"), headroom, peak())
    }

    /** The brightest value in the window, read back in a format that can hold more than white. */
    private suspend fun peak(): Float? {
        val view = window.decorView
        if (!hasWindowFocus() || view.width == 0 || view.height == 0) return null
        val bitmap = Bitmap.createBitmap(maxOf(1, view.width / 3), maxOf(1, view.height / 3), Bitmap.Config.RGBA_F16, false, ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB))
        val copied = suspendCancellableCoroutine { c -> runCatching { PixelCopy.request(window, bitmap, { c.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper())) }.onFailure { c.resume(false) } }
        if (!copied) return null
        return withContext(Dispatchers.Default) {
            val data = ShortArray(bitmap.byteCount / 2).also { bitmap.copyPixelsToBuffer(ShortBuffer.wrap(it)) }
            bitmap.recycle()
            var top = 0f
            for (k in data.indices) if (k % 4 != 3) { val x = Half.toFloat(data[k]); if (x > top) top = x }
            top
        }
    }

    /** Reloads without the HDR answer, or with it, at the same moment of the video. */
    private fun compare() {
        on = !on
        unlock(on)
        val at = web.url?.let(Uri::parse) ?: return
        web.loadUrl(if (at.getQueryParameter("v") == null) at.toString() else at.buildUpon().clearQuery().apply {
            at.queryParameterNames.filter { it != "t" }.forEach { appendQueryParameter(it, at.getQueryParameter(it)) }
            appendQueryParameter("t", "${time}s")
        }.build().toString())
    }

    private fun unlock(on: Boolean) {
        script?.remove(); script = null
        if (on && display?.isHdr == true && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) script = WebViewCompat.addDocumentStartJavaScript(web, asset("hdr.js"), setOf("*"))
    }

    private fun asset(name: String) = assets.open(name).bufferedReader().use { it.readText() }

    private fun version() = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.') ?: "missing"

    private fun bars(show: Boolean) = WindowCompat.getInsetsController(window, window.decorView).run { if (show) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars()) }

    override fun onPause() { super.onPause(); if (::web.isInitialized) web.onPause() }
    override fun onResume() { super.onResume(); if (::web.isInitialized) web.onResume() }

    override fun onDestroy() {
        if (::web.isInitialized) {
            (web.parent as? ViewGroup)?.removeView(web)
            web.clearCache(true)
            web.destroy()
            CookieManager.getInstance().flush()
        }
        super.onDestroy()
    }

    companion object {
        private fun isWeb(url: String) = url.startsWith("https://") || url.startsWith("http://")

        fun open(c: Context, url: String) = Intent(c, HdrWebActivity::class.java).putExtra("url", url)
    }
}
