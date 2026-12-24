package app.pineapple.hdr

import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.pineapple.core.Stream
import app.pineapple.core.isTenBit
import app.pineapple.ui.IconButton
import app.pineapple.ui.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoSession

/** What to play. Held in memory rather than sent through the system, since it can carry a site's cookies. */
class VideoRequest(val youTube: String?, val stream: Stream?, val title: String, val startMs: Long)

/** One selectable picture quality. */
private class Quality(val label: String, val override: TrackSelectionOverride)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Video(request: VideoRequest) {
    var ready by remember { mutableStateOf(request.stream?.let { Playable(request.title, it, hdr = it.hdr) }) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        if (request.youTube != null) runCatching { withContext(Dispatchers.IO) { YouTubeClient.load(request.youTube) } }
            .onSuccess { ready = it }.onFailure { error = (it as? java.io.IOException)?.takeIf { e -> e.javaClass == java.io.IOException::class.java }?.message ?: "Couldn't reach YouTube" }
    }
    val r = ready
    when {
        error != null -> Failed(error!!) { ready = request.stream?.let { Playable(request.title, it, hdr = it.hdr) }; error = null; attempt++ }
        r != null -> Playback(r, request.startMs) { error = it }
        else -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
    }
}

@Composable
private fun Failed(text: String, retry: () -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text("This video can't open in the HDR player", color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(text, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        TextButton(retry) { Text("Try again") }
        TextButton(activity::finish) { Text("Back to the page") }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun player(activity: ComponentActivity, p: Playable): ExoPlayer {
    val stream = p.stream
    val http = DefaultHttpDataSource.Factory().setUserAgent(if (p.manifest != null) YouTubeClient.AGENT else GeckoSession.getDefaultUserAgent())
    val source = if (stream == null) http else ResolvingDataSource.Factory(http) { it.withAdditionalHeaders(stream.headersFor(it.uri.host)) }
    return ExoPlayer.Builder(activity).setMediaSourceFactory(DefaultMediaSourceFactory(source)).setHandleAudioBecomingNoisy(true)
        .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).build().apply {
            if (p.manifest != null) setMediaSource(DashMediaSource.Factory(source).createMediaSource(DashManifestParser().parse(Uri.EMPTY, p.manifest.byteInputStream())))
            else setMediaItem(MediaItem.Builder().setUri(stream!!.url).setMimeType(when (stream.kind) { Stream.Kind.HLS -> MimeTypes.APPLICATION_M3U8; Stream.Kind.DASH -> MimeTypes.APPLICATION_MPD; else -> null }).build())
        }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun Playback(playable: Playable, startMs: Long, onError: (String) -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    val screenHdr = remember { @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.isHdr }
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var size by remember { mutableStateOf(0) }
    // Null until the stream says what it is, so the picture never starts on the wrong kind of surface.
    var hdr by remember { mutableStateOf(if (playable.hdr) true else null) }
    var boost by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(true) }
    var waiting by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableStateOf(0) }
    var position by remember { mutableLongStateOf(startMs) }
    var length by remember { mutableLongStateOf(0) }
    var qualities by remember { mutableStateOf(emptyList<Quality>()) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var preferred by remember { mutableStateOf<TrackSelectionOverride?>(null) }
    val player = remember {
        player(activity, playable).apply {
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) { ratio = s.width * s.pixelWidthHeightRatio / s.height; size = s.height } }
                override fun onIsPlayingChanged(on: Boolean) { playing = on }
                override fun onPlaybackStateChanged(state: Int) { waiting = state == Player.STATE_BUFFERING }
                override fun onTracksChanged(t: Tracks) {
                    val video = t.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    if (qualities.isEmpty()) {
                        qualities = video.flatMap { g -> (0 until g.length).filter(g::isTrackSupported).map { g to it } }
                            .sortedWith(compareByDescending<Pair<Tracks.Group, Int>> { (g, i) -> g.getTrackFormat(i).height }.thenByDescending { (g, i) -> g.getTrackFormat(i).bitrate })
                            .map { (g, i) -> Quality(label(g.getTrackFormat(i), playable.hdr), TrackSelectionOverride(g.mediaTrackGroup, i)) }.distinctBy { it.label }
                        // Left alone, the player picks by bitrate and may skip a site's 10-bit version.
                        if (screenHdr && !playable.hdr) video.map { g -> g to (0 until g.length).filter { g.isTrackSupported(it) && (g.getTrackFormat(it).isHdr() || isTenBit(g.getTrackFormat(it).codecs)) } }
                            .firstOrNull { it.second.isNotEmpty() && it.first.length > 1 || it.second.isNotEmpty() && video.size > 1 }
                            ?.let { (g, at) -> preferred = TrackSelectionOverride(g.mediaTrackGroup, at); trackSelectionParameters = trackSelectionParameters.buildUpon().setOverrideForType(preferred!!).build() }
                    }
                }
                override fun onPlayerError(e: PlaybackException) = onError(if (e.errorCode in 2000..2999) "The site refused or dropped the stream (${e.errorCodeName})" else "The phone couldn't play this format (${e.errorCodeName})")
            })
            addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                // The decoder's own input is the truth about the stream; the playlist's label only stands in when it says nothing.
                override fun onVideoInputFormatChanged(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, f: Format, d: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                    val known = f.colorInfo?.colorTransfer.let { it != null && it != Format.NO_VALUE }
                    val now = f.isHdr() || playable.hdr && !known
                    // Boosting swaps the decoder to another surface, which a mislabelled HDR stream must never reach.
                    if (hdr != now) hdr = now
                }
            })
            if (startMs > 0) seekTo(startMs)
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val pause = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        activity.lifecycle.addObserver(pause)
        onDispose { activity.lifecycle.removeObserver(pause); player.release() }
    }
    LaunchedEffect(ratio, size) { if (size > 0) activity.requestedOrientation = if (ratio > 1f) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT }
    LaunchedEffect(controls) { while (controls) { position = player.currentPosition; length = player.duration.takeIf { it != C.TIME_UNSET } ?: 0; delay(250) } }
    LaunchedEffect(controls, playing, touched) { if (controls && playing) { delay(4000); controls = false } }

    val canBoost = remember { screenHdr && BoostView.supported }
    val boosting = canBoost && boost && hdr == false
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures(onDoubleTap = { player.seekTo((player.currentPosition + if (it.x < this.size.width / 2) -10_000 else 10_000).coerceAtLeast(0)); controls = true; touched++ }) { controls = !controls }
    }) {
        key(boosting) {
            val fit = Modifier.align(Alignment.Center).aspectRatio(ratio)
            if (boosting) AndroidView({ BoostView(it, PEAK) { s -> if (s != null) player.setVideoSurface(s) else player.clearVideoSurface() } }, fit, onRelease = BoostView::release)
            else AndroidView({ SurfaceView(it).also(player::setVideoSurfaceView) }, fit, onRelease = player::clearVideoSurfaceView)
        }
        if (waiting) LoadingIndicator(Modifier.align(Alignment.Center))
        if (controls) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).safeDrawingPadding().padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                IconButton(activity::finish) { Icon(Icons.Default.Close, "Close player", tint = Color.White) }
                Text(playable.title, Modifier.weight(1f), Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    when { hdr == null -> ""; hdr == true && screenHdr -> "HDR"; hdr == true -> "HDR video, SDR screen"; boosting -> "HDR Boost"; else -> "SDR" } + if (size > 0) "  ${size}p" else "",
                    Modifier.padding(end = 12.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
                )
            }
            Column(Modifier.align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).safeDrawingPadding().padding(horizontal = 20.dp)) {
                if (length > 0) Slider(position.toFloat().coerceIn(0f, length.toFloat()), { position = it.toLong(); player.seekTo(position); touched++ }, valueRange = 0f..length.toFloat())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ if (player.isPlaying) player.pause() else player.play(); touched++ }) { Text(if (playing) "Pause" else "Play") }
                    Text(if (length > 0) "${clock(position)} / ${clock(length)}" else "Live", Modifier.weight(1f), Color.White)
                    if (hdr == false && canBoost) TextButton({ boost = !boost; touched++ }) { Text(if (boost) "Boost on" else "Boost off") }
                    if (qualities.size > 1) Box {
                        var open by remember { mutableStateOf(false) }
                        TextButton({ open = true; touched++ }) { Text(chosen ?: "Auto quality") }
                        DropdownMenu(open, { open = false }) {
                            fun choose(q: Quality?) {
                                open = false; chosen = q?.label; touched++
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).apply { (q?.override ?: preferred)?.let(::setOverrideForType) }.build()
                            }
                            DropdownMenuItem({ Text("Auto quality") }, { choose(null) })
                            qualities.forEach { q -> DropdownMenuItem({ Text(q.label) }, { choose(q) }) }
                        }
                    }
                }
            }
        }
    }
}

/** Ordinary white is about a quarter of what boosted highlights reach. */
private const val PEAK = 4f

private fun label(f: Format, hdr: Boolean) = when {
    f.height <= 0 -> "${maxOf(1, f.bitrate / 1000)} kbps"
    else -> "${minOf(f.height, f.width.takeIf { it > 0 } ?: f.height)}p" + (if (f.frameRate > 31) "${f.frameRate.toInt()}" else "") + if (hdr || f.isHdr()) " HDR" else if (isTenBit(f.codecs)) " 10-bit" else ""
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun Format.isHdr() = colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG }

private fun clock(ms: Long) = (ms / 1000).let { if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60) }
