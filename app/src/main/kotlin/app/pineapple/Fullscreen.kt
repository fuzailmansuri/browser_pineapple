package app.pineapple

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import app.pineapple.browser.Browser
import app.pineapple.core.turnsToLandscape
import app.pineapple.ui.Glyphs
import app.pineapple.ui.Line
import app.pineapple.ui.Switch
import app.pineapple.ui.Symbol
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession

private fun prefs(c: Context) = c.getSharedPreferences("pineapple", Context.MODE_PRIVATE)
fun turnsWide(c: Context) = prefs(c).getBoolean("turnWide", true)

/** The switch in Settings. It covers full-screen video on pages and in the player. */
@Composable
fun TurnWideLine() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(turnsWide(context)) }
    Line("Turn wide videos sideways", "In full screen, even with auto-rotate off", leading = Symbol(Glyphs.Turn), trailing = { Switch(on, { on = it; prefs(context).edit().putBoolean("turnWide", it).apply() }) })
}

/**
 * A page's full-screen video: sideways if it is wide, and the screen stays on while it plays.
 * Only the engine's media session knows the picture's size, so this listens in front of the one already there.
 */
@Composable
fun WideVideo(browser: Browser) {
    val session = browser.current?.session
    val full = browser.fullScreen
    val activity = LocalContext.current as? Activity
    val view = LocalView.current
    var wide by remember(session) { mutableStateOf(false) }
    var playing by remember(session) { mutableStateOf(PlaybackService.isPlaying(session)) }
    DisposableEffect(session) {
        val inner = session?.mediaSessionDelegate
        val listen = session?.let { Listen(inner, { w, h -> wide = turnsToLandscape(w, h) }, { playing = it }) }
        if (listen != null) session.mediaSessionDelegate = listen
        onDispose { if (listen != null && session.mediaSessionDelegate === listen) session.mediaSessionDelegate = inner }
    }
    val turn = full && wide && activity != null && turnsWide(activity)
    DisposableEffect(turn) {
        val before = activity?.requestedOrientation
        if (turn) activity!!.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (turn) activity!!.requestedOrientation = before!! }
    }
    DisposableEffect(full && playing) {
        view.keepScreenOn = full && playing
        onDispose { view.keepScreenOn = false }
    }
}

private class Listen(val next: MediaSession.Delegate?, val size: (Long, Long) -> Unit, val playing: (Boolean) -> Unit) : MediaSession.Delegate {
    override fun onActivated(s: GeckoSession, m: MediaSession) { next?.onActivated(s, m) }
    override fun onDeactivated(s: GeckoSession, m: MediaSession) { playing(false); next?.onDeactivated(s, m) }
    override fun onMetadata(s: GeckoSession, m: MediaSession, meta: MediaSession.Metadata) { next?.onMetadata(s, m, meta) }
    override fun onFeatures(s: GeckoSession, m: MediaSession, features: Long) { next?.onFeatures(s, m, features) }
    override fun onPlay(s: GeckoSession, m: MediaSession) { playing(true); next?.onPlay(s, m) }
    override fun onPause(s: GeckoSession, m: MediaSession) { playing(false); next?.onPause(s, m) }
    override fun onStop(s: GeckoSession, m: MediaSession) { playing(false); next?.onStop(s, m) }
    override fun onPositionState(s: GeckoSession, m: MediaSession, state: MediaSession.PositionState) { next?.onPositionState(s, m, state) }
    override fun onFullscreen(s: GeckoSession, m: MediaSession, enabled: Boolean, meta: MediaSession.ElementMetadata?) {
        if (enabled && meta != null) size(meta.width, meta.height)
        next?.onFullscreen(s, m, enabled, meta)
    }
}
