package app.pineapple.browser

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One thing that can be turned off, kept in the settings. */
class Toggle(private val prefs: SharedPreferences, private val key: String, default: Boolean = true) {
    var on by mutableStateOf(prefs.getBoolean(key, default))
        private set
    fun choose(value: Boolean) { on = value; prefs.edit().putBoolean(key, value).apply() }
}

/** The parts of the start page, in the order chosen. */
enum class StartPart(val label: String) { GREETING("Greeting"), TABS("Open tabs"), FAVORITES("Favorites") }

class Switches(private val prefs: SharedPreferences) {
    /** Off unless chosen, so nobody loses a tab they didn't ask to lose. A new key, so the old silent rule stops for everyone. */
    val closeOld = Toggle(prefs, "closeOld", false)
    val appLinks = Toggle(prefs, "appLinks")
    val backToApp = Toggle(prefs, "backToApp")
    val closeEmpty = Toggle(prefs, "closeEmpty")
    val camera = Toggle(prefs, "cameraUpload")
    val sitePrint = Toggle(prefs, "sitePrint")
    val pullToClose = Toggle(prefs, "pullToClose")
    val followSwipe = Toggle(prefs, "followSwipe")

    var startOrder by mutableStateOf(prefs.getString("startOrder", null).orEmpty().split(',').mapNotNull { n -> StartPart.entries.find { it.name == n } }.let { (it + StartPart.entries).distinct() })
        private set
    var startHidden by mutableStateOf(prefs.getStringSet("startHidden", null).orEmpty().toSet())
        private set

    fun shows(part: StartPart) = part.name !in startHidden
    fun chooseShown(part: StartPart, on: Boolean) { startHidden = if (on) startHidden - part.name else startHidden + part.name; prefs.edit().putStringSet("startHidden", startHidden).apply() }
    fun moveUp(part: StartPart) {
        val at = startOrder.indexOf(part)
        if (at <= 0) return
        startOrder = startOrder.toMutableList().apply { add(at - 1, removeAt(at)) }
        prefs.edit().putString("startOrder", startOrder.joinToString(",") { it.name }).apply()
    }
}
