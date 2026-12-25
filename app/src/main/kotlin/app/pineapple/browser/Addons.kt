package app.pineapple.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pineapple.core.Urls
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtension.PermissionPromptResponse
import org.mozilla.geckoview.WebExtensionController

class Suggested(val slug: String, val name: String, val detail: String, val license: String)

/** Firefox add-ons the user installs. The engine accepts only ones Mozilla has signed. They stay out of private tabs. */
class Addons(private val engine: Engine, private val ask: (Ask) -> Unit, private val say: (String) -> Unit, private val openPage: (String) -> Unit) {
    val installed = mutableStateListOf<WebExtension>()
    var busy by mutableStateOf<String?>(null)
        private set
    private val actions = HashMap<String, WebExtension.Action>()
    private val controller = engine.runtime.webExtensionController

    init {
        controller.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(e: WebExtension, permissions: Array<String>, origins: Array<String>, data: Array<String>): GeckoResult<PermissionPromptResponse> {
                val r = GeckoResult<PermissionPromptResponse>()
                fun answer(yes: Boolean): () -> Unit = { r.complete(PermissionPromptResponse(yes, false, false)) }
                ask(Ask.Message("Add ${e.metaData.name}?", explain(permissions, origins, data), "Add", "Cancel", answer(true), answer(false), answer(false)))
                return r
            }
            override fun onUpdatePrompt(e: WebExtension, permissions: Array<String>, origins: Array<String>, data: Array<String>) = question("${e.metaData.name} needs more access", permissions, origins, data)
            override fun onOptionalPrompt(e: WebExtension, permissions: Array<String>, origins: Array<String>, data: Array<String>) = question("${e.metaData.name} asks for more access", permissions, origins, data)
        })
        refresh(update = true)
    }

    private fun question(title: String, permissions: Array<String>, origins: Array<String>, data: Array<String>): GeckoResult<AllowOrDeny> {
        val r = GeckoResult<AllowOrDeny>()
        ask(Ask.Message(title, explain(permissions, origins, data), "Allow", "Don't allow", { r.complete(AllowOrDeny.ALLOW) }, { r.complete(AllowOrDeny.DENY) }, { r.complete(AllowOrDeny.DENY) }))
        return r
    }

    private fun refresh(update: Boolean = false) {
        controller.list().accept({ all ->
            val mine = all.orEmpty().filter { !it.isBuiltIn }
            installed.clear(); installed.addAll(mine)
            mine.forEach { listen(it); if (update && it.metaData.enabled) controller.update(it).accept({ new -> if (new != null) refresh() }, {}) }
        }, {})
    }

    private fun listen(e: WebExtension) {
        e.setActionDelegate(object : WebExtension.ActionDelegate {
            override fun onBrowserAction(e: WebExtension, s: GeckoSession?, a: WebExtension.Action) { actions[e.id] = a }
            override fun onTogglePopup(e: WebExtension, a: WebExtension.Action) = engine.openPanel()
            override fun onOpenPopup(e: WebExtension, a: WebExtension.Action) = engine.openPanel()
        })
        e.tabDelegate = object : WebExtension.TabDelegate {
            override fun onNewTab(source: WebExtension, details: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? = engine.openTab?.let { GeckoResult.fromValue(it(details.url.orEmpty())) }
            override fun onOpenOptionsPage(source: WebExtension) { options(source) }
        }
    }

    fun install(slug: String) = installFrom("https://addons.mozilla.org/firefox/downloads/latest/$slug/latest.xpi", slug)

    /** Also takes files from elsewhere, such as a project's GitHub releases. They must carry Mozilla's signature too. */
    fun installFrom(url: String, name: String = url) {
        if (busy != null) return
        busy = name
        controller.install(url, WebExtensionController.INSTALLATION_METHOD_MANAGER)
            .accept({ e -> busy = null; refresh(); say("${e?.metaData?.name ?: "Add-on"} added") }, { t ->
                busy = null
                val code = (t as? WebExtension.InstallException)?.code
                if (code != WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED) say(when (code) {
                    WebExtension.InstallException.ErrorCodes.ERROR_NETWORK_FAILURE -> "The add-on could not be downloaded"
                    WebExtension.InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED -> "Mozilla hasn't signed this add-on, so it can't be added"
                    else -> "This add-on doesn't work here"
                })
            })
    }

    fun turn(e: WebExtension, on: Boolean) { (if (on) controller.enable(e, WebExtensionController.EnableSource.USER) else controller.disable(e, WebExtensionController.EnableSource.USER)).accept({ refresh() }, { refresh() }) }
    fun remove(e: WebExtension) { controller.uninstall(e).accept({ actions.remove(e.id); refresh() }, { say("It could not be removed") }) }
    fun options(e: WebExtension) { engine.closePanel(); e.metaData.optionsPageUrl?.takeIf { it.isNotEmpty() }?.let(openPage) }
    /** Opens the add-on's own window, or its settings when it has none. */
    fun show(e: WebExtension) { actions[e.id]?.click() ?: options(e) }

    companion object {
        val SUGGESTED = listOf(
            Suggested("darkreader", "Dark Reader", "Dark mode for every site", "MIT"),
            Suggested("bitwarden-password-manager", "Bitwarden", "Passwords, synced with your computer", "GPL 3.0, parts under Bitwarden's own licence"),
            Suggested("sponsorblock", "SponsorBlock", "Skips sponsors on YouTube pages", "GPL 3.0"),
            Suggested("consent-o-matic", "Consent-O-Matic", "Answers cookie pop-ups for you", "MIT"),
            Suggested("return-youtube-dislikes", "Return YouTube Dislike", "Brings the count back", "GPL 3.0"),
            Suggested("clearurls", "ClearURLs", "Removes tracking from links", "LGPL 3.0"),
            Suggested("search_by_image", "Search by Image", "Finds where a picture comes from", "GPL 3.0"),
            Suggested("styl-us", "Stylus", "Restyle sites your way", "GPL 3.0"),
            Suggested("violentmonkey", "Violentmonkey", "Run your own scripts on sites", "MIT"),
        )
        private val PAGE = Regex("https://addons\\.mozilla\\.org/(?:[\\w-]+/)?(?:firefox|android)/addon/([\\w~.%-]+)/?(?:[?#].*)?")
        /** GitHub's download links lose the .xpi ending on the way, so the headers count too. */
        fun isAddon(url: String, headers: Map<String, String>): Boolean {
            fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value.orEmpty().lowercase()
            if (!url.startsWith("https://") && Urls.host(url) != "127.0.0.1") return false
            return url.substringBefore('?').endsWith(".xpi", true) || header("content-type").startsWith("application/x-xpinstall") || header("content-disposition").trimEnd('"').endsWith(".xpi")
        }
        /** The add-on a page on Mozilla's site is about. */
        fun slug(url: String) = PAGE.matchEntire(url)?.groupValues?.get(1)

        fun explain(permissions: Array<String>, origins: Array<String>, data: Array<String>): String {
            val out = mutableListOf<String>()
            val everywhere = origins.any { it == "<all_urls>" || it.startsWith("*://*/") || it.startsWith("http://*/") || it.startsWith("https://*/") }
            if (everywhere) out += "Read and change everything on all sites, including what you type"
            else if (origins.isNotEmpty()) out += "Read and change " + origins.take(5).joinToString { it.substringAfter("://").substringBefore("/") } + if (origins.size > 5) " and ${origins.size - 5} more" else ""
            permissions.forEach { p -> when (p) {
                "tabs", "webNavigation" -> "See which pages are open"; "history" -> "Read your history"; "cookies" -> "Read and change cookies"
                "clipboardRead" -> "Read what you copied"; "downloads" -> "Download files"; "geolocation" -> "See your location"
                "nativeMessaging" -> "Talk to other apps"; "proxy" -> "Change how you connect"; "privacy" -> "Change privacy settings"; "webRequest" -> "Watch your traffic"
                else -> null
            }?.let { if (it !in out) out += it } }
            if (data.any { it != "none" }) out += "Collects: " + data.filter { it != "none" }.joinToString()
            return if (out.isEmpty()) "It asks for no special access." else "It will be able to:\n\n" + out.joinToString("\n") { "• $it" }
        }
    }
}
