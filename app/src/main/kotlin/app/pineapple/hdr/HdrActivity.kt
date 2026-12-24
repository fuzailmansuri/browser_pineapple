package app.pineapple.hdr

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.pineapple.core.HdrBoost
import app.pineapple.ui.PineappleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoSession
import java.io.File
import java.nio.ByteBuffer

/** Full-screen photo and video viewer in the display's HDR mode, which web pages in this engine cannot use. */
class HdrActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        window.colorMode = ActivityInfo.COLOR_MODE_HDR
        val photo = intent.getStringExtra("photo")
        val video = intent.getStringExtra("video")
        setContent {
            PineappleTheme(0, dark = true) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    if (photo != null) Photo(File(photo)) else if (video != null) Video(video, intent.getStringExtra("page"))
                }
            }
        }
    }

    companion object {
        fun photo(c: Context, file: File) = Intent(c, HdrActivity::class.java).putExtra("photo", file.path)
        fun video(c: Context, url: String, page: String) = Intent(c, HdrActivity::class.java).putExtra("video", url).putExtra("page", page)
    }
}

private class Loaded(val original: Bitmap, val boosted: Bitmap?, val native: Boolean)

@Composable
private fun Photo(file: File) {
    var image by remember { mutableStateOf<Loaded?>(null) }
    var failed by remember { mutableStateOf(false) }
    var boost by remember { mutableStateOf(true) }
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
            when {
                it.native -> Text("HDR", color = Color.White)
                it.boosted != null -> Button({ boost = !boost }) { Text(if (boost) "HDR Boost on" else "HDR Boost off") }
                else -> Text("This phone or Android version can't show HDR photos", color = Color.White)
            }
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
    val pq = Build.VERSION.SDK_INT >= 33 && (space == ColorSpace.get(ColorSpace.Named.BT2020_PQ) || space == ColorSpace.get(ColorSpace.Named.BT2020_HLG))
    if (Build.VERSION.SDK_INT < 34) return Loaded(bitmap, null, pq)
    if (pq || bitmap.hasGainmap()) return Loaded(bitmap, null, true)
    return Loaded(bitmap, boosted(bitmap), false)
}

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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun Video(url: String, page: String?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var hdr by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0) }
    var length by remember { mutableLongStateOf(0) }
    val player = remember {
        val http = DefaultHttpDataSource.Factory().setUserAgent(GeckoSession.getDefaultUserAgent()).setDefaultRequestProperties(page?.let { mapOf("Referer" to it) }.orEmpty())
        ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build().apply {
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) ratio = s.width * s.pixelWidthHeightRatio / s.height; hdr = videoFormat.isHdr() }
                override fun onIsPlayingChanged(on: Boolean) { playing = on }
                override fun onPlayerError(e: PlaybackException) { error = true }
            })
            setMediaItem(MediaItem.fromUri(Uri.parse(url)))
            playWhenReady = true
            prepare()
        }
    }
    val window = (context as ComponentActivity).window
    DisposableEffect(Unit) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val pause = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause() }
        context.lifecycle.addObserver(pause)
        onDispose { context.lifecycle.removeObserver(pause); player.release() }
    }
    LaunchedEffect(controls) { while (controls) { position = player.currentPosition; length = player.duration.takeIf { it != C.TIME_UNSET } ?: 0; delay(250) } }
    if (error) return Message("This video only plays inside its page")
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { controls = !controls } }) {
        AndroidView({ SurfaceView(it).also(player::setVideoSurfaceView) }, Modifier.align(Alignment.Center).aspectRatio(ratio))
        if (controls) Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 20.dp)) {
            if (length > 0) Slider(position.toFloat(), { position = it.toLong(); player.seekTo(position) }, valueRange = 0f..length.toFloat())
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                TextButton({ if (playing) player.pause() else player.play() }) { Text(if (playing) "Pause" else "Play") }
                Text("${clock(position)} / ${clock(length)}" + if (hdr) "  HDR" else "", color = Color.White)
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun Format?.isHdr() = this?.colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG }

private fun clock(ms: Long) = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }
