package app.pineapple.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pineapple.core.TabInfo
import org.mozilla.geckoview.GeckoSession

/** A tab's identity and live page state. [session] is null while the tab sleeps. */
class Tab(info: TabInfo) {
    var info by mutableStateOf(info)
    val id get() = info.id

    /** Private tabs each get their own cookies. Pop-ups and links opened from one stay with it, so sign-ins work. */
    var identity: String? = if (info.private) "private-${info.id}" else null

    var session: GeckoSession? by mutableStateOf(null)
    /** Scroll, form and history state, so waking a tab looks like it never slept. */
    var state: GeckoSession.SessionState? = null

    /** The last frame of the page being left, shown until the next page has something to show. */
    var held by mutableStateOf<android.graphics.Bitmap?>(null)
        private set
    private var holding = 0
    private var committed = false

    /** Starts holding. Hand the frame to what this returns; it is ignored if the next page got there first. */
    fun hold(): (android.graphics.Bitmap?) -> Unit { val turn = ++holding; committed = false; held = null; return { b -> if (turn == holding && !committed) held = b } }
    /** The engine has switched pages. Returns a number for [release], or null when nothing is being held. */
    fun commit(): Int? { committed = true; return holding.takeIf { held != null } }
    fun release(turn: Int = holding) { if (turn == holding) { holding++; held = null } }
    /** The next page has drawn something. Before the switch that can only be the old page. */
    fun drawn() { if (empty) return; painted = true; if (committed) release() }

    /** The load ended. If it was cancelled before the engine switched pages, the old page is still the live one. Returns a number for [release]. */
    fun ended(): Int { started = false; drawn(); return holding }

    /** False until the engine has drawn something of this session; the surface is black or blank before that. */
    var painted by mutableStateOf(false)
    /** On the empty page every session starts with. */
    var empty = false
    /** Between the start and the end of a load. */
    var started = false
    var progress by mutableFloatStateOf(1f)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var secure by mutableStateOf(true)
    var desktop by mutableStateOf(false)
    /** The page's video, when the native player can open it. */
    var video by mutableStateOf<app.pineapple.core.Stream?>(null)
    /** Waiting for the page to say where its video is up to. */
    var onTime: ((Double) -> Unit)? = null
    /** How long the page took, once it has finished. */
    var speed by mutableStateOf<String?>(null)
    /** How many passages are new since the last visit. */
    var changes by mutableStateOf(0)
    /** The page's text, for handing to the assistant. In memory only. */
    var text: String? by mutableStateOf(null)
    var port: org.mozilla.geckoview.WebExtension.Port? = null
    /** The page's language, when it isn't the user's and can be translated. */
    var language by mutableStateOf<String?>(null)
    var myLanguage by mutableStateOf(java.util.Locale.getDefault().language)
    var offered by mutableStateOf(false)
    var translated by mutableStateOf(false)
    var blocked by mutableStateOf("")
    /** The tab that opened this one, to return to when it closes. */
    var opener: String? = null
}
