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

    var session: GeckoSession? by mutableStateOf(null)
    /** Scroll, form and history state, so waking a tab looks like it never slept. */
    var state: GeckoSession.SessionState? = null

    /** False until the engine has drawn this session once; the surface is black before that. */
    var painted by mutableStateOf(false)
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
    var blocked by mutableStateOf("")
    /** The tab that opened this one, to return to when it closes. */
    var opener: String? = null
}
