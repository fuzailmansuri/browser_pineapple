package app.pineapple.hdr

import app.pineapple.ui.Button
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.pineapple.core.HdrBoost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/** Full-screen photo and video viewer in the display's HDR mode, which web pages in this engine cannot use. */
class HdrActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        window.colorMode = ActivityInfo.COLOR_MODE_HDR
        val photo = intent.getStringExtra("photo")
        // Gone if Android restarted the app: there is nothing to resume, so go back to the page.
        val video = pending
        if (video?.private == true) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if (photo == null && video == null) return finish()
        setContent {
            PlayerTheme(video?.space ?: 0, video?.private == true) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    if (photo != null) Photo(File(photo)) else if (video != null) Video(video)
                }
            }
        }
    }

    companion object {
        fun photo(c: Context, file: File) = Intent(c, HdrActivity::class.java).putExtra("photo", file.path)
        private var pending: VideoRequest? = null
        fun video(c: Context, request: VideoRequest): Intent { pending = request; return Intent(c, HdrActivity::class.java) }
    }
}

private class Loaded(val original: Bitmap, val boosted: Bitmap?, val native: Boolean)

@Composable
private fun Photo(file: File) {
    var image by remember { mutableStateOf<Loaded?>(null) }
    var failed by remember { mutableStateOf(false) }
    var boost by remember { mutableStateOf(false) }
    LaunchedEffect(file) { image = withContext(Dispatchers.Default) { runCatching { load(file) }.getOrNull() }; failed = image == null }
    if (failed) Message("This picture can't be opened")
    val it = image ?: return
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val zoom = rememberTransformableState { z, p, _ -> scale = (scale * z).coerceIn(1f, 8f); pan = if (scale == 1f) Offset.Zero else pan + p }
    Box(Modifier.fillMaxSize()) {
        Image(
            (if (boost) it.boosted ?: it.original else it.original).asImageBitmap(), null,
            Modifier.fillMaxSize().transformable(zoom).pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 3f; pan = Offset.Zero }) }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y },
            contentScale = ContentScale.Fit,
        )
        Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp)) {
            val screen = LocalConfiguration.current.isScreenHdr
            // On a screen without HDR there is nothing true to say or to offer.
            if (screen && it.native) Text("HDR", color = Color.White)
            else if (screen && it.boosted != null) Button({ boost = !boost }) { Text(if (boost) "Show original" else "Brighten highlights") }
        }
    }
}

@Composable
private fun Message(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) { Text(text, color = Color.White) }

private fun load(file: File): Loaded {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val side = maxOf(info.size.width, info.size.height)
        if (side > 4096) d.setTargetSize(maxOf(1, info.size.width * 4096 / side), maxOf(1, info.size.height * 4096 / side))
    }
    val space = bitmap.colorSpace
    val pq = pqOrHlg(space)
    if (Build.VERSION.SDK_INT < 34) return Loaded(bitmap, null, pq)
    if (pq || bitmap.hasGainmap()) return Loaded(bitmap, null, true)
    return Loaded(bitmap, boosted(bitmap), false)
}

internal fun pqOrHlg(space: ColorSpace?) = Build.VERSION.SDK_INT >= 33 && (space == ColorSpace.get(ColorSpace.Named.BT2020_PQ) || space == ColorSpace.get(ColorSpace.Named.BT2020_HLG))

@RequiresApi(34)
private fun boosted(source: Bitmap): Bitmap {
    val w = maxOf(1, source.width / 4)
    val h = maxOf(1, source.height / 4)
    val small = Bitmap.createScaledBitmap(source, w, h, true)
    val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
    val boost = HdrBoost()
    val map = boost.map(pixels, w, h)
    val gains = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
    val rows = ByteArray(gains.rowBytes * h)
    for (y in 0 until h) map.copyInto(rows, y * gains.rowBytes, y * w, (y + 1) * w)
    gains.copyPixelsFromBuffer(ByteBuffer.wrap(rows))
    return source.copy(Bitmap.Config.ARGB_8888, false).apply {
        gainmap = Gainmap(gains).apply {
            setRatioMin(1f, 1f, 1f); setRatioMax(boost.peak, boost.peak, boost.peak); setGamma(1f, 1f, 1f)
            setEpsilonSdr(0f, 0f, 0f); setEpsilonHdr(0f, 0f, 0f)
            minDisplayRatioForHdrTransition = 1f; displayRatioForFullHdr = boost.peak
        }
    }
}
