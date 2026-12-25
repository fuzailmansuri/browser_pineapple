package app.pineapple.hdr

import app.pineapple.ui.Line
import app.pineapple.ui.Group
import app.pineapple.ui.Glyphs
import app.pineapple.ui.FilledIconButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.Lock
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.activity.compose.BackHandler
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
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
import app.pineapple.ui.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoSession

/** What to play. Held in memory rather than sent through the system, since it can carry a site's cookies. */
class VideoRequest(val youTube: String?, val stream: Stream?, val title: String, val startMs: Long, val private: Boolean = false)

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
        r != null -> Playback(r, request.startMs, request.youTube) { error = it }
        else -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
    }
}

@Composable
private fun Failed(text: String, retry: () -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text("This video can't open in the player", color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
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
private fun Playback(playable: Playable, startMs: Long, youTube: String?, onError: (String) -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    val screenHdr = remember { @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.isHdr }
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var size by remember { mutableStateOf(0) }
    // Null until the stream says what it is, so the picture never starts on the wrong kind of surface.
    var hdr by remember { mutableStateOf(if (playable.hdr) true else null) }
    var boost by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var waiting by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableStateOf(0) }
    var position by remember { mutableLongStateOf(startMs) }
    var length by remember { mutableLongStateOf(0) }
    var qualities by remember { mutableStateOf(emptyList<Quality>()) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var preferred by remember { mutableStateOf<TrackSelectionOverride?>(null) }
    var captions by remember { mutableStateOf(emptyList<Quality>()) }
    var caption by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf("") }
    var speed by remember { mutableFloatStateOf(1f) }
    var fast by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var hint by remember { mutableStateOf<Hint?>(null) }
    var sleepAt by remember { mutableLongStateOf(0) }
    var small by remember { mutableStateOf(false) }
    val prefs = remember { activity.getSharedPreferences("pineapple", android.content.Context.MODE_PRIVATE) }
    var skipping by remember { mutableStateOf(prefs.getBoolean("skipSponsors", true)) }
    var skips by remember { mutableStateOf(emptyList<LongRange>()) }
    val player = remember {
        player(activity, playable).apply {
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) { ratio = s.width * s.pixelWidthHeightRatio / s.height; size = s.height } }
                override fun onIsPlayingChanged(on: Boolean) { playing = on }
                override fun onPlaybackStateChanged(state: Int) { waiting = state == Player.STATE_BUFFERING; if (state == Player.STATE_ENDED) controls = true }
                override fun onCues(c: androidx.media3.common.text.CueGroup) { said = c.cues.mapNotNull { it.text?.toString() }.joinToString("\n") }
                override fun onTracksChanged(t: Tracks) {
                    val video = t.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    captions = t.groups.filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { g -> (0 until g.length).filter(g::isTrackSupported).map { i -> g.getTrackFormat(i).let { f -> Quality(f.label ?: f.labels.firstOrNull()?.value ?: f.language ?: "Captions", TrackSelectionOverride(g.mediaTrackGroup, i)) } } }.distinctBy { it.label }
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
                override fun onPlayerError(e: PlaybackException) = if (caption != null) {
                    // Captions come from a separate address. Losing them should not stop the video.
                    caption = null; said = ""
                    trackSelectionParameters = trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    prepare(); hint = Hint("Captions aren't available")
                } else onError(if (e.errorCode in 2000..2999) "The site refused or dropped the stream (${e.errorCodeName})" else "The phone couldn't play this format (${e.errorCodeName})")
            })
            addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                // The decoder's own input is the truth about the stream; the playlist's label only stands in when it says nothing.
                override fun onVideoInputFormatChanged(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, f: Format, d: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                    val now = f.isHdr(playable.hdr)
                    if (hdr != now) hdr = now
                }
            })
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            if (startMs > 0) seekTo(startMs)
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        val pause = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        activity.lifecycle.addObserver(pause)
        val window = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> {
            small = it.isInPictureInPictureMode
            // Closing the small window closes the video; tapping it brings the full player back.
            if (!small && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) activity.finish()
        }
        activity.addOnPictureInPictureModeChangedListener(window)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(window); activity.lifecycle.removeObserver(pause); player.release() }
    }
    LaunchedEffect(ratio, size) { if (size > 0) activity.requestedOrientation = if (ratio > 1f) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT }
    // A paused video lets the screen turn off like anything else.
    LaunchedEffect(playing, waiting) { activity.window.run { if (playing || waiting) addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    LaunchedEffect(controls) { if (controls) activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { position = player.currentPosition; length = player.duration.takeIf { it != C.TIME_UNSET } ?: 0; delay(250) } } }
    LaunchedEffect(controls, playing, touched, panel) { if (controls && playing && panel == null) { delay(4000); controls = false } }
    LaunchedEffect(hint) { if (hint != null) { delay(900); hint = null } }
    LaunchedEffect(youTube, skipping) { skips = if (youTube != null && skipping) withContext(Dispatchers.IO) { runCatching { Skips.load(youTube) }.getOrDefault(emptyList()) } else emptyList() }
    LaunchedEffect(skips, playing) {
        // A marked stretch is skipped once, so seeking back into it still works.
        val left = skips.toMutableList()
        while (playing && left.isNotEmpty()) {
            val at = player.currentPosition
            left.firstOrNull { at in it.first until it.last - 500 }?.let { player.seekTo(it.last); left.remove(it); skips = skips - setOf(it); hint = Hint("Skipped a sponsor") }
            delay(300)
        }
    }
    LaunchedEffect(sleepAt) { if (sleepAt > 0) { delay(sleepAt - android.os.SystemClock.elapsedRealtime()); player.pause(); sleepAt = 0 } }
    LaunchedEffect(speed, fast) { player.setPlaybackSpeed(if (fast) 2f else speed) }
    val levels = remember { Levels(activity, activity.window) }
    val scope = rememberCoroutineScope()
    BackHandler(locked || panel != null) { if (panel != null) panel = null else { controls = true; touched++; hint = Hint("Controls are locked") } }
    fun jump(ms: Long) { player.seekTo((player.currentPosition + ms).coerceIn(0, if (length > 0) length else Long.MAX_VALUE)); position = player.currentPosition; touched++; hint = Hint(if (ms < 0) "10 seconds back" else "10 seconds ahead") }

    val canBoost = remember { screenHdr && BoostView.supported }
    val boosting = canBoost && boost && hdr == false
    var scrub by remember { mutableStateOf<Long?>(null) }
    val drags = Modifier.playerDrags(
        start = { levels.refresh() },
        brightness = { levels.brightness += it; hint = Hint("${(levels.brightness * 100).toInt()}%", Glyphs.Sun, levels.brightness) },
        volume = { levels.volume += it; hint = Hint("${(levels.volume * 100).toInt()}%", Glyphs.Volume, levels.volume) },
        // Two minutes for a full swipe, or the whole of a shorter video.
        seek = { if (length > 0) { val to = ((scrub ?: player.currentPosition) + (it * minOf(length, 120_000)).toLong()).coerceIn(0, length); scrub = to; hint = Hint(clock(to)) } },
        zoom = { fill = it; hint = Hint(if (it) "Fill screen" else "Fit to screen") },
        end = { scrub?.let { player.seekTo(it); position = it }; scrub = null },
    )
    val taps = Modifier.pointerInput(Unit) {
        detectTapGestures(
            onDoubleTap = { jump(if (it.x < this.size.width / 2) -10_000 else 10_000) },
            onLongPress = { if (player.isPlaying) { fast = true; hint = Hint("2x while held") } },
            onPress = { tryAwaitRelease(); fast = false },
        ) { controls = !controls }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().then(if (locked) Modifier.pointerInput(Unit) { detectTapGestures { controls = !controls } } else drags.then(taps))) {
        val wide = maxWidth / maxHeight > ratio
        val fit = if (wide != fill) Modifier.requiredSize(maxHeight * ratio, maxHeight) else Modifier.requiredSize(maxWidth, maxWidth / ratio)
        key(boosting) {
            if (boosting) AndroidView({ BoostView(it, PEAK) { s -> if (s != null) player.setVideoSurface(s) else player.clearVideoSurface() } }, fit.align(Alignment.Center), onRelease = BoostView::release)
            else AndroidView({ SurfaceView(it).also(player::setVideoSurfaceView) }, fit.align(Alignment.Center), onRelease = player::clearVideoSurfaceView)
        }
        if (said.isNotEmpty()) Text(said, Modifier.align(Alignment.BottomCenter).padding(bottom = if (controls && !small) 120.dp else 24.dp, start = 24.dp, end = 24.dp).background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 4.dp), Color.White, style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (small) return@BoxWithConstraints
        if (waiting && !controls) LoadingIndicator(Modifier.align(Alignment.Center))
        hint?.let { HintPill(it, Modifier.align(Alignment.TopCenter)) }
        if (controls && locked) FilledIconButton({ locked = false; touched++ }, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp)) { Icon(Icons.Default.Lock, "Unlock controls") }
        if (controls && !locked) Controls(
            title = playable.title,
            badge = when { hdr == null -> ""; hdr == true && screenHdr -> "HDR"; hdr == true -> "HDR video, SDR screen"; boosting -> "SDR, brightened"; else -> "SDR" } + if (size > 0) "  ${size}p" else "",
            playing, waiting, position, length, player.bufferedPosition,
            onClose = activity::finish,
            onPlay = { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); if (player.isPlaying) player.pause() else player.play(); touched++ },
            onJump = ::jump,
            onSeek = { position = it; player.seekTo(it); touched++ },
            onLock = { locked = true; panel = null; touched++; hint = Hint("Locked. Tap the lock to unlock") },
            onWindow = {
                panel = null; controls = false
                val shape = if (ratio in 0.42f..2.39f) android.util.Rational((ratio * 1000).toInt(), 1000) else android.util.Rational(16, 9)
                if (!runCatching { activity.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(shape).build()) }.getOrDefault(false)) hint = Hint("This phone doesn't allow a floating window")
            },
            onDownload = {
                // One tap saves what is on screen; other sizes are in the player's settings.
                hint = Hint("Starting download")
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { Saving.choices(playable) } }
                        .onSuccess { all -> Saving.best(all, size, hdr == true).let { saveVideo(activity, playable.title.ifEmpty { "Video" }, it); hint = Hint("Downloading. ${it.label}") } }
                        .onFailure { panel = Panel.Failed((it as? java.io.IOException)?.message ?: "This video can't be downloaded") }
                }
            },
            onMore = { panel = Panel.More },
        )
        panel?.let { open ->
            SidePanel({ panel = null }, Modifier.align(Alignment.CenterEnd)) {
                when (open) {
                    Panel.Finding -> LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                    is Panel.Failed -> Text(open.reason, Modifier.padding(16.dp), Color.White)
                    is Panel.Save -> Group("Download", "Saved to Downloads, in the original quality. Keep to videos you have the right to save.") {
                        open.choices.forEach { c -> Line(c.label, onClick = { panel = null; saveVideo(activity, playable.title.ifEmpty { "Video" }, c); hint = Hint("Downloading. ${c.label}") }) }
                    }
                    Panel.More -> {
                        Chips("Speed", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f), speed, { "${it}x".replace(".0x", "x") }) { speed = it }
                        if (qualities.size > 1) Chips("Quality", listOf<Quality?>(null) + qualities, qualities.find { it.label == chosen }, { it?.label ?: "Auto" }) { q ->
                            chosen = q?.label
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).apply { (q?.override ?: preferred)?.let(::setOverrideForType) }.build()
                        }
                        if (captions.isNotEmpty()) Chips("Captions", listOf<Quality?>(null) + captions, captions.find { it.label == caption }, { it?.label ?: "Off" }) { q ->
                            caption = q?.label; said = ""
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, q == null).apply { if (q != null) setOverrideForType(q.override) }.build()
                        }
                        Chips("Sleep timer", listOf(0, 15, 30, 60), if (sleepAt == 0L) 0 else ((sleepAt - android.os.SystemClock.elapsedRealtime()) / 60_000 + 1).toInt().let { m -> listOf(15, 30, 60).first { m <= it || it == 60 } }, { if (it == 0) "Off" else "$it min" }) { sleepAt = if (it == 0) 0 else android.os.SystemClock.elapsedRealtime() + it * 60_000L }
                        Group {
                            Line("Download in another quality", "Or only the sound", {
                                panel = Panel.Finding
                                scope.launch { panel = runCatching { withContext(Dispatchers.IO) { Saving.choices(playable) } }.fold({ Panel.Save(it) }, { Panel.Failed((it as? java.io.IOException)?.message ?: "This video can't be downloaded") }) }
                            })
                            if (hdr == false && canBoost) Line("Brighten highlights", "An effect for ordinary video, not real HDR", trailing = { Switch(boost, { boost = it }) })
                            Line("Fill screen", "Or pinch the video", trailing = { Switch(fill, { fill = it }) })
                            Line("Repeat", trailing = { Switch(repeat, { repeat = it; player.repeatMode = if (it) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }) })
                            if (youTube != null) Line("Skip sponsors", "Uses SponsorBlock's community marks. It gets a short code shared by many videos, not the video itself.", trailing = { Switch(skipping, { skipping = it; prefs.edit().putBoolean("skipSponsors", it).apply() }) })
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
    else -> "${minOf(f.height, f.width.takeIf { it > 0 } ?: f.height)}p" + (if (f.frameRate > 31) "${f.frameRate.toInt()}" else "") + if (f.isHdr(hdr)) " HDR" else if (isTenBit(f.codecs)) " 10-bit" else ""
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun Format.isHdr() = colorInfo?.colorTransfer.let { it == C.COLOR_TRANSFER_ST2084 || it == C.COLOR_TRANSFER_HLG }

/** A site saying it has HDR counts only for versions that could be: ten bits a color, with nothing in the video saying otherwise. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun Format.isHdr(claimed: Boolean) = isHdr() || claimed && colorInfo?.colorTransfer.let { it == null || it == Format.NO_VALUE } && isTenBit(codecs)

internal fun clock(ms: Long) = (ms / 1000).let { if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60) }
