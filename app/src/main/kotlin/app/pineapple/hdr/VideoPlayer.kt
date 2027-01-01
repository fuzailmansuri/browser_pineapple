package app.pineapple.hdr

import app.pineapple.ui.Line
import app.pineapple.ui.Group
import app.pineapple.ui.Glyphs
import app.pineapple.ui.FilledIconButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.activity.compose.BackHandler
import android.content.pm.ActivityInfo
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import app.pineapple.core.Stream
import app.pineapple.Transfers
import app.pineapple.core.at
import app.pineapple.core.captionText
import app.pineapple.core.isTenBit
import app.pineapple.core.parseCaptions
import app.pineapple.core.pictureLabel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.common.text.Cue
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import app.pineapple.ui.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What to play. Held in memory rather than sent through the system, since it can carry a site's cookies. */
class VideoRequest(val youTube: String?, val stream: Stream?, val title: String, val startMs: Long, val private: Boolean = false, val space: Int = 0)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Video(request: VideoRequest) {
    var ready by remember { mutableStateOf(request.stream?.let { Playable(request.title, it, hdr = it.hdr) }) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // Where to pick up after a failure, and whether the phone's own decoder was the reason.
    var from by remember { mutableStateOf<Long?>(null) }
    var software by remember { mutableStateOf(false) }
    // YouTube's addresses run out or get refused mid-video. New ones are asked for once by itself, then only when told to.
    var renewed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        if (request.youTube != null) runCatching { withContext(Dispatchers.IO) { YouTubeClient.load(request.youTube) } }
            .onSuccess { ready = it }.onFailure { error = (it as? java.io.IOException)?.takeIf { e -> e.javaClass == java.io.IOException::class.java }?.message ?: "Couldn't reach YouTube" }
    }
    val r = ready
    when {
        error != null -> Failed(error!!) { ready = request.stream?.let { Playable(request.title, it, hdr = it.hdr) }; error = null; renewed = false; attempt++ }
        r != null -> key(r, software) {
            Playback(r, from ?: request.startMs, request.youTube, request.private, software, { from = it; software = true }) { why, at ->
                from = at
                if (request.youTube != null && !renewed) { renewed = true; ready = null; attempt++ } else error = why
            }
        }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun Playback(playable: Playable, startMs: Long, youTube: String?, private: Boolean, software: Boolean, onSoftware: (Long) -> Unit, onError: (String, Long) -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    @Suppress("DEPRECATION") val screen = remember { screenHdr(activity.windowManager.defaultDisplay) }
    val screenHdr = remember { @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.isHdr }
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var size by remember { mutableStateOf(0) }
    // Null until the stream says what it is, so the picture never starts on the wrong kind of surface.
    var hdr by remember { mutableStateOf(if (playable.hdr) true else null) }
    var playing by remember { mutableStateOf(true) }
    var waiting by remember { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    var touched by remember { mutableStateOf(0) }
    var position by remember { mutableLongStateOf(0) }
    var length by remember { mutableLongStateOf(0) }
    var preferred by remember { mutableStateOf<TrackSelectionOverride?>(null) }
    val o = remember { Options() }
    var kind by remember { mutableStateOf<String?>(null) }
    var pictureDecoder by remember { mutableStateOf<String?>(null) }
    var soundDecoder by remember { mutableStateOf<String?>(null) }
    var cues by remember { mutableStateOf(emptyList<Cue>()) }
    var wide by remember { mutableStateOf(0) }
    var view by remember { mutableStateOf<SurfaceView?>(null) }
    var said by remember { mutableStateOf("") }
    var fast by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var hint by remember { mutableStateOf<Hint?>(null) }
    var sleepAt by remember { mutableLongStateOf(0) }
    var small by remember { mutableStateOf(false) }
    val prefs = remember { activity.getSharedPreferences("pineapple", android.content.Context.MODE_PRIVATE).also { o.skipping = it.getBoolean("skipSponsors", true); o.size = it.getInt("captionSize", 1).coerceIn(0, 2) } }
    val local = playable.stream?.url?.startsWith("http") == false
    val address = remember { if (private) null else youTube ?: playable.stream?.url }
    // The page's own place wins; a video opened at its start goes on from where it was stopped.
    val start = remember { if (startMs > 5000 || address == null) startMs else Places.get(activity, address)?.also { hint = Hint("Continued from ${clock(it)}") } ?: startMs }
    var skips by remember { mutableStateOf(emptyList<LongRange>()) }
    // Failures since the video last played well, and when the last one was.
    val failures = remember { longArrayOf(0, 0) }
    var again by remember { mutableStateOf(0) }
    val player = remember {
        player(activity, playable, software).apply {
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) { ratio = s.width * s.pixelWidthHeightRatio / s.height; size = s.height; wide = s.width } }
                override fun onIsPlayingChanged(on: Boolean) { playing = on }
                override fun onPlaybackStateChanged(state: Int) { waiting = state == Player.STATE_BUFFERING; if (state == Player.STATE_ENDED) { val part = o.part; if (part != null) { seekTo(part.first); play() } else controls = true } }
                override fun onCues(c: androidx.media3.common.text.CueGroup) { cues = c.cues }
                override fun onTracksChanged(t: Tracks) {
                    val video = t.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    fun all(kind: Int) = t.groups.filter { it.type == kind }.flatMap { g -> (0 until g.length).filter(g::isTrackSupported).map { i -> g to i } }
                    o.captions = all(C.TRACK_TYPE_TEXT).map { (g, i) -> g.getTrackFormat(i).let { f -> Track(f.label ?: f.labels.firstOrNull()?.value ?: f.language ?: "Captions", TrackSelectionOverride(g.mediaTrackGroup, i)) } }.distinctBy { it.label }
                    o.sounds = all(C.TRACK_TYPE_AUDIO).sortedByDescending { (g, i) -> g.getTrackFormat(i).bitrate }.map { (g, i) -> Track(soundLabel(g.getTrackFormat(i)), TrackSelectionOverride(g.mediaTrackGroup, i)) }.distinctBy { it.label }
                    if (o.qualities.isEmpty()) {
                        // Of two versions of one quality, the one the phone's own decoder can play comes first.
                        o.qualities = all(C.TRACK_TYPE_VIDEO)
                            .sortedWith(compareByDescending<Pair<Tracks.Group, Int>> { (g, i) -> g.getTrackFormat(i).height }.thenByDescending { (g, i) -> g.getTrackFormat(i).onPhone(activity) }.thenByDescending { (g, i) -> g.getTrackFormat(i).bitrate })
                            .map { (g, i) -> Track(label(g.getTrackFormat(i), playable.hdr), TrackSelectionOverride(g.mediaTrackGroup, i)) }.distinctBy { it.label }
                        // Left alone, the player picks by bitrate and may skip a site's 10-bit version. Software decoding would lose its HDR, so it doesn't count.
                        if (screenHdr && !playable.hdr) video.map { g -> g to (0 until g.length).filter { g.isTrackSupported(it) && (g.getTrackFormat(it).isHdr() || isTenBit(g.getTrackFormat(it).codecs)) && g.getTrackFormat(it).onPhone(activity) } }
                            .firstOrNull { it.second.isNotEmpty() && it.first.length > 1 || it.second.isNotEmpty() && video.size > 1 }
                            ?.let { (g, at) -> preferred = TrackSelectionOverride(g.mediaTrackGroup, at); trackSelectionParameters = trackSelectionParameters.buildUpon().setOverrideForType(preferred!!).build() }
                    }
                }
                override fun onPlayerError(e: PlaybackException) { if (e.errorCode in PlaybackException.ERROR_CODE_DECODER_INIT_FAILED..PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED && !software) {
                    onSoftware(currentPosition)
                } else if (o.caption != null) {
                    // Captions come from a separate address. Losing them should not stop the video.
                    o.caption = null; cues = emptyList()
                    trackSelectionParameters = trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                    prepare(); hint = Hint("Captions aren't available")
                } else if (failures[0] < RETRIES || android.os.SystemClock.elapsedRealtime() - failures[1] > 60_000) {
                    // A dropped connection or a decoder upset by a jump is usually fine a moment later, from the same place.
                    failures[0] = if (android.os.SystemClock.elapsedRealtime() - failures[1] > 60_000) 1 else failures[0] + 1
                    failures[1] = android.os.SystemClock.elapsedRealtime(); again++
                } else onError(if (e.errorCode in 2000..2999) "The site refused or dropped the stream (${e.errorCodeName})" else "The phone couldn't play this format (${e.errorCodeName})", currentPosition) }
            })
            addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                // The decoder's own input is the truth about the stream; the playlist's label only stands in when it says nothing.
                override fun onVideoInputFormatChanged(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, f: Format, d: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                    val now = f.isHdr(playable.hdr)
                    if (hdr != now) hdr = now
                    kind = f.hdrKind(playable.hdr, isDolbyVision(pictureDecoder))
                }
                override fun onVideoDecoderInitialized(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, name: String, at: Long, took: Long) { pictureDecoder = name; kind = videoFormat?.hdrKind(playable.hdr, isDolbyVision(name)) }
                override fun onAudioDecoderInitialized(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, name: String, at: Long, took: Long) { soundDecoder = name }
                private var told = false
                override fun onDroppedVideoFrames(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, count: Int, ms: Long) {
                    if (!told && isSoftware(pictureDecoder) && ms > 0 && count * 1000L / ms >= 5) { told = true; hint = Hint(if (o.qualities.size > 1) "This phone can't keep up. Try a lower quality" else "This format is hard work for this phone") }
                }
            })
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            if (start > 0) seekTo(start)
            playWhenReady = true
            prepare()
        }
    }
    LaunchedEffect(again) { if (again > 0) { waiting = true; delay(400L * failures[0] * failures[0]); player.prepare() } }
    var louder by remember { mutableStateOf<android.media.audiofx.LoudnessEnhancer?>(null) }
    val remote = remember { Remote(activity, player, if (private) "Private tab" else playable.title.ifEmpty { "Video" }) }
    fun keepPlace() { if (address != null) Places.put(activity, address, player.currentPosition, player.duration.takeIf { it != C.TIME_UNSET } ?: 0) }
    fun picture(on: Boolean) { player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build() }
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        val pause = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) {
                keepPlace()
                // Decoding a picture nobody sees only drains the battery.
                if (o.listen && player.isPlaying && !activity.isFinishing) { picture(false); player.setWakeMode(C.WAKE_MODE_NETWORK); remote.listen() } else { player.pause(); remote.rest(true) }
            }
            if (e == Lifecycle.Event.ON_START) { picture(true); player.setWakeMode(C.WAKE_MODE_NONE); remote.endListening(); remote.rest(false) }
        }
        activity.lifecycle.addObserver(pause)
        val window = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> {
            small = it.isInPictureInPictureMode
            // Closing the small window closes the video; tapping it brings the full player back.
            if (!small && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) activity.finish()
        }
        activity.addOnPictureInPictureModeChangedListener(window)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(window); activity.lifecycle.removeObserver(pause); keepPlace(); louder?.release(); remote.release(); player.release() }
    }
    LaunchedEffect(ratio, size) { if (size > 0 && app.pineapple.turnsWide(activity)) activity.requestedOrientation = if (ratio > 1f) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT }
    // A paused video lets the screen turn off like anything else.
    LaunchedEffect(playing, waiting) { activity.window.run { if (playing || waiting && player.playWhenReady) addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    LaunchedEffect(controls) { if (controls) activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { position = player.currentPosition; length = player.duration.takeIf { it != C.TIME_UNSET } ?: 0; delay(250) } } }
    LaunchedEffect(controls, playing, touched, panel) { if (controls && playing && panel == null) { delay(4000); controls = false } }
    LaunchedEffect(hint) { hint?.let { delay(if (it.icon != null) 900 else 900 + it.text.length * 35L); hint = null } }
    LaunchedEffect(youTube, o.skipping) { skips = if (youTube != null && o.skipping) withContext(Dispatchers.IO) { runCatching { Skips.load(youTube) }.getOrDefault(emptyList()) } else emptyList() }
    LaunchedEffect(skips, playing) {
        // A marked stretch is skipped once, so seeking back into it still works.
        val left = skips.toMutableList()
        while (playing && left.isNotEmpty()) {
            val at = player.currentPosition
            left.firstOrNull { at in it.first until it.last - 500 }?.let { player.seekTo(it.last); left.remove(it); skips = skips - setOf(it); hint = Hint("Skipped a sponsor") }
            delay(300)
        }
    }
    LaunchedEffect(sleepAt) { if (sleepAt > 0) { delay(sleepAt - android.os.SystemClock.elapsedRealtime()); player.pause(); sleepAt = 0; o.sleep = 0 } }
    val opening = remember { arrayOf({}) }
    val scope = rememberCoroutineScope()
    val act = remember { object : Actions {
        private fun choose(type: Int, t: Track?, otherwise: TrackSelectionOverride? = null, off: Boolean = false) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type, off).apply { (t?.override ?: otherwise)?.let(::setOverrideForType) }.build()
        }
        override fun quality(t: Track?) { o.quality = t?.label; choose(C.TRACK_TYPE_VIDEO, t, preferred) }
        override fun sound(t: Track?) { o.sound = t?.label; choose(C.TRACK_TYPE_AUDIO, t) }
        override fun caption(t: Track?) { o.caption = t?.label; o.file = null; o.lines = emptyList(); cues = emptyList(); choose(C.TRACK_TYPE_TEXT, t, off = t == null) }
        override fun openCaptions() = opening[0]()
        override fun part() {
            val at = player.currentPosition
            val from = o.partFrom
            when {
                o.part != null -> { o.part = null; o.partFrom = null }
                from == null -> { o.partFrom = at; hint = Hint("Play on, then end the part") }
                at < from + 1000 -> { o.partFrom = null; hint = Hint("A part must end after it starts") }
                else -> { o.part = from..at; panel = null; hint = Hint("Repeating ${clock(from)} to ${clock(at)}") }
            }
        }
        override fun turn() { activity.requestedOrientation = if (activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        override fun picture() { view?.let { v -> scope.launch { hint = Hint(if (savePicture(activity, v, wide, size, playable.title.ifEmpty { "Video" } + " " + clock(player.currentPosition).replace(':', '.'), private)) "Picture saved to Downloads" else "This picture can't be saved") } } }
        override fun save() {
            panel = Panel.Finding
            scope.launch { panel = runCatching { withContext(Dispatchers.IO) { Saving.choices(playable) } }.fold({ Panel.Save(it) }, { Panel.Failed((it as? java.io.IOException)?.message ?: "This video can't be downloaded") }) }
        }
        override fun sleep(minutes: Int) { o.sleep = minutes; sleepAt = if (minutes == 0) 0 else android.os.SystemClock.elapsedRealtime() + minutes * 60_000L }
        override fun skipping(on: Boolean) { o.skipping = on; prefs.edit().putBoolean("skipSponsors", on).apply() }
        override fun size(n: Int) { o.size = n; prefs.edit().putInt("captionSize", n).apply() }
        override fun go(to: Panel) { panel = to }
    } }
    LaunchedEffect(o.speed, fast) { player.setPlaybackSpeed(if (fast) maxOf(2f, o.speed) else o.speed) }
    LaunchedEffect(o.repeat) { player.repeatMode = if (o.repeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    LaunchedEffect(o.part, playing) { o.part?.let { part -> while (playing) { if (player.currentPosition !in part) player.seekTo(part.first); delay(60) } } }
    LaunchedEffect(o.lines, o.delay) { if (o.lines.isEmpty()) said = "" else activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { said = o.lines.at(player.currentPosition - o.delay); delay(100) } } }
    LaunchedEffect(o.louder) {
        // Made only when asked for, and gone with the video.
        val effect = louder ?: if (o.louder == 0 || player.audioSessionId == C.AUDIO_SESSION_ID_UNSET) null else runCatching { android.media.audiofx.LoudnessEnhancer(player.audioSessionId) }.getOrNull()?.also { louder = it }
        if (effect == null) { if (o.louder != 0) { o.louder = 0; hint = Hint("This phone doesn't allow louder sound") } } else runCatching { effect.setTargetGain(o.louder * 600); effect.enabled = o.louder > 0 }
    }
    LaunchedEffect(panel) { if (panel == Panel.Details) activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { o.details = details(player, pictureDecoder, soundDecoder, kind, screen); delay(1000) } } }
    LaunchedEffect(o.softer, view, hdr) { if (android.os.Build.VERSION.SDK_INT >= 35 && hdr == true) view?.setDesiredHdrHeadroom(floatArrayOf(0f, 3f, 1.6f)[o.softer]) }
    val levels = remember { Levels(activity, activity.window) }
    BackHandler(locked || panel != null) { if (panel == Panel.Details) panel = Panel.More else if (panel != null) panel = null else { controls = true; touched++; hint = Hint("Controls are locked") } }
    fun jump(ms: Long) { player.seekTo((player.currentPosition + ms).coerceIn(0, if (length > 0) length else Long.MAX_VALUE)); position = player.currentPosition; touched++; hint = Hint(if (ms < 0) "10 seconds back" else "10 seconds ahead") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching {
                val name = activity.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                val bytes = activity.contentResolver.openInputStream(uri)!!.use { input -> java.io.ByteArrayOutputStream().also { out -> val b = ByteArray(1 shl 16); while (out.size() <= MOST_CAPTIONS) { val n = input.read(b); if (n < 0) break; out.write(b, 0, n) } }.toByteArray() }
                (name ?: "Caption file") to if (bytes.size > MOST_CAPTIONS) emptyList() else parseCaptions(captionText(bytes))
            }.getOrNull() }
            if (found == null || found.second.isEmpty()) hint = Hint("That isn't a caption file this player can read")
            else { act.caption(null); o.file = found.first; o.lines = found.second; o.delay = 0; hint = Hint("Captions on") }
        }
    }
    // The chooser is only known here, below the actions that open it.
    opening[0] = { picker.launch(arrayOf("*/*")) }
    val canBoost = remember { screenHdr && BoostView.supported }
    val boosting = canBoost && o.boost && hdr == false
    var scrub by remember { mutableStateOf<Long?>(null) }
    val drags = Modifier.playerDrags(
        start = { levels.refresh() },
        brightness = { levels.brightness += it; hint = Hint("${(levels.brightness * 100).toInt()}%", Glyphs.Sun, levels.brightness) },
        volume = { levels.volume += it; hint = Hint("${(levels.volume * 100).toInt()}%", Glyphs.Volume, levels.volume) },
        // Two minutes for a full swipe, or the whole of a shorter video.
        seek = { if (length > 0) { val to = ((scrub ?: player.currentPosition) + (it * minOf(length, 120_000)).toLong()).coerceIn(0, length); scrub = to; hint = Hint(clock(to)) } },
        zoom = { o.fill = it; hint = Hint(if (it) "Fill screen" else "Fit to screen") },
        end = { scrub?.let { player.seekTo(it); position = it }; scrub = null },
    )
    val taps = Modifier.pointerInput(Unit) {
        detectTapGestures(
            onDoubleTap = { jump(if (it.x < this.size.width / 2) -10_000 else 10_000) },
            onLongPress = { if (player.isPlaying) { fast = true; hint = Hint("${maxOf(2f, o.speed)}x while held".replace(".0x", "x")) } },
            onPress = { tryAwaitRelease(); fast = false },
        ) { controls = !controls }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().then(if (locked) Modifier.pointerInput(Unit) { detectTapGestures { controls = !controls } } else drags.then(taps))) {
        val fit = if ((maxWidth / maxHeight > ratio) != o.fill) Modifier.requiredSize(maxHeight * ratio, maxHeight) else Modifier.requiredSize(maxWidth, maxWidth / ratio)
        key(boosting) {
            if (boosting) AndroidView({ BoostView(it, PEAK) { s -> if (s != null) player.setVideoSurface(s) else player.clearVideoSurface() } }, fit.align(Alignment.Center), onRelease = BoostView::release)
            else AndroidView({ SurfaceView(it).also(player::setVideoSurfaceView).also { v -> view = v } }, fit.align(Alignment.Center), onRelease = { player.clearVideoSurfaceView(it); view = null })
            // Captions that are pictures, as on discs.
            PictureCues(cues, fit.align(Alignment.Center))
        }
        val words = if (o.lines.isNotEmpty()) said else cues.mapNotNull { it.text?.toString() }.joinToString("\n")
        if (words.isNotEmpty()) Text(words, Modifier.align(Alignment.BottomCenter).padding(bottom = if (controls && !small) 120.dp else 24.dp, start = 24.dp, end = 24.dp).background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 4.dp), Color.White, style = if (small) MaterialTheme.typography.labelSmall else listOf(MaterialTheme.typography.titleMedium, MaterialTheme.typography.titleLarge, MaterialTheme.typography.headlineMedium)[o.size], textAlign = TextAlign.Center)
        if (small) return@BoxWithConstraints
        if (waiting && !controls) LoadingIndicator(Modifier.align(Alignment.Center))
        hint?.let { HintPill(it, Modifier.align(Alignment.TopCenter)) }
        if (controls && locked) FilledIconButton({ locked = false; touched++ }, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp)) { Icon(Glyphs.Lock, "Unlock controls") }
        androidx.compose.animation.AnimatedVisibility(controls && !locked, Modifier.fillMaxSize(), androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)), androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180))) { Box(Modifier.fillMaxSize()) { Controls(
            title = playable.title,
            badge = (if (hdr == null) "" else pictureLabel(if (hdr == true) kind ?: "HDR" else null, isSoftware(pictureDecoder), screenHdr, boosting)) + if (size > 0) "  ${size}p" else "",
            playing, waiting, position, length, player.bufferedPosition,
            onClose = activity::finish,
            onPlay = { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); if (player.isPlaying) player.pause() else player.play(); touched++ },
            onJump = ::jump,
            onSeek = { position = it; player.seekTo(it); touched++ },
            onScrub = { touched++ },
            onDownload = if (local) null else ({
                // One tap saves what is on screen; other sizes are in the player's settings.
                hint = Hint("Starting download")
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { Saving.choices(playable) } }
                        .onSuccess { all -> Saving.best(all, size, hdr == true).let { saveVideo(activity, playable.title.ifEmpty { "Video" }, it, private); hint = Hint("Downloading. ${it.label}") } }
                        .onFailure { panel = Panel.Failed((it as? java.io.IOException)?.message ?: "This video can't be downloaded") }
                }
            }),
            onMore = { panel = Panel.More },
            bar = Bar(speedName(o.speed), if (o.qualities.size > 1) o.quality ?: "Auto" else null, o.caption != null || o.file != null, o.fill, panel,
                onOpen = { panel = it; touched++ }, onFill = { o.fill = !o.fill; touched++ }, onTurn = { act.turn(); touched++ },
                onWindow = { panel = null; controls = false; if (!remote.float(ratio)) hint = Hint("This phone doesn't allow a floating window") },
                onLock = { locked = true; panel = null; touched++; hint = Hint("Locked. Tap the lock to unlock") }),
        ) } }
        panel?.let { open ->
            SidePanel({ panel = null }) {
                when (open) {
                    Panel.Finding -> LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                    is Panel.Failed -> Text(open.reason, Modifier.padding(16.dp), Color.White)
                    is Panel.Save -> SaveOptions(open.choices) { c -> panel = null; saveVideo(activity, playable.title.ifEmpty { "Video" }, c, private); hint = Hint("Downloading. ${c.label}") }
                    Panel.More -> MainOptions(o, Abilities(hdr == false && canBoost, hdr == true && screenHdr && !isSoftware(pictureDecoder) && android.os.Build.VERSION.SDK_INT >= 35, view != null && size > 0, !local, youTube != null, hdr == true), act)
                    Panel.Captions -> CaptionOptions(o, act)
                    Panel.Sound -> SoundOptions(o, act)
                    Panel.Details -> Details(o, act)
                    Panel.Speed -> SpeedOptions(o)
                    Panel.Quality -> QualityOptions(o, act)
                }
            }
        }
    }
}

/** Saves what is on screen as a picture. The system turns HDR into ordinary color on the way. */
private suspend fun savePicture(activity: ComponentActivity, view: SurfaceView, width: Int, height: Int, title: String, private: Boolean): Boolean {
    val shot = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    val ok = suspendCancellableCoroutine { c -> runCatching { android.view.PixelCopy.request(view, shot, { c.resume(it == android.view.PixelCopy.SUCCESS) }, android.os.Handler(android.os.Looper.getMainLooper())) }.onFailure { c.resume(false) } }
    return ok && withContext(Dispatchers.IO) {
        runCatching { Transfers.save(activity, title.take(80) + ".png", "image/png", private) { uri -> activity.contentResolver.openOutputStream(uri)!!.use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }.isSuccess
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PictureCues(cues: List<Cue>, modifier: Modifier) {
    val pictures = cues.filter { it.bitmap != null }
    if (pictures.isNotEmpty()) androidx.compose.foundation.Canvas(modifier) {
        pictures.forEach { c ->
            val b = c.bitmap!!
            fun set(v: Float, other: Float) = if (v == Cue.DIMEN_UNSET) other else v
            val w = set(c.size, 0.8f) * this.size.width
            val h = if (c.bitmapHeight != Cue.DIMEN_UNSET) c.bitmapHeight * this.size.height else w * b.height / b.width
            fun edge(at: Float, length: Float, anchor: Int) = at - when (anchor) { Cue.ANCHOR_TYPE_MIDDLE -> length / 2; Cue.ANCHOR_TYPE_END -> length; else -> 0f }
            val x = edge(set(c.position, 0.5f) * this.size.width, w, if (c.position == Cue.DIMEN_UNSET) Cue.ANCHOR_TYPE_MIDDLE else c.positionAnchor)
            val y = edge(set(c.line, 0.95f) * this.size.height, h, if (c.line == Cue.DIMEN_UNSET) Cue.ANCHOR_TYPE_END else c.lineAnchor)
            drawImage(b.asImageBitmap(), dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt()), dstSize = androidx.compose.ui.unit.IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)))
        }
    }
}

/** Ordinary white is about a quarter of what boosted highlights reach. */
private const val PEAK = 4f

/** How often one bad stretch is tried again before the viewer is told. */
private const val RETRIES = 3

/** The longest films have captions far below this. */
private const val MOST_CAPTIONS = 4 shl 20

internal fun clock(ms: Long) = (ms / 1000).let { if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60) }
