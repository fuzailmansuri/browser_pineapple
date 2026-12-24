package app.pineapple.hdr

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.Window
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Brightness and volume as 0..1. Brightness applies to the player only and ends with it. */
class Levels(context: Context, private val window: Window) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val steps = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    var volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / steps
        set(v) { field = v.coerceIn(0f, 1f); audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(field * steps), 0) }
    var brightness = window.attributes.screenBrightness.takeIf { it >= 0 } ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)
        set(v) { field = v.coerceIn(0.01f, 1f); window.attributes = window.attributes.apply { screenBrightness = field } }
    /** The volume keys may have moved it since. */
    fun refresh() { val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC); if (now != Math.round(volume * steps)) volume = now.toFloat() / steps }
}

/** Up and down on the left is brightness, on the right volume; sideways seeks; two fingers zoom. */
fun Modifier.playerDrags(start: () -> Unit, brightness: (Float) -> Unit, volume: (Float) -> Unit, seek: (Float) -> Unit, zoom: (Boolean) -> Unit, end: () -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // The edges belong to the system's own swipes.
        val edge = 36.dp.toPx()
        if (down.position.y < edge || down.position.y > size.height - edge) return@awaitEachGesture
        var moved = Offset.Zero
        var mode = 0
        var spread = 0f
        while (true) {
            val e = awaitPointerEvent()
            val on = e.changes.filter { it.pressed }
            if (on.isEmpty()) break
            if (on.size >= 2) {
                val now = (on[0].position - on[1].position).getDistance()
                if (mode != 4) { mode = 4; spread = now } else if (abs(now - spread) > 48.dp.toPx()) { zoom(now > spread); spread = now }
                on.forEach { it.consume() }
                continue
            }
            if (mode == 4) continue
            val d = on[0].positionChange()
            moved += d
            if (mode == 0) {
                if (e.changes.any { it.isConsumed } || moved.getDistance() < viewConfiguration.touchSlop * 1.5f) continue
                mode = if (abs(moved.x) > abs(moved.y)) 3 else if (down.position.x < size.width / 2) 1 else 2
                start()
            }
            on[0].consume()
            when (mode) { 1 -> brightness(-d.y / (size.height * 0.7f)); 2 -> volume(-d.y / (size.height * 0.7f)); 3 -> seek(d.x / size.width) }
        }
        if (mode != 0) end()
    }
}
