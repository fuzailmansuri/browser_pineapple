package app.pineapple.browser

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pineapple.core.Stream
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

/** The browser engine and its two bundled extensions: uBlock Origin and the page helper. */
class Engine(context: Context) {
    val runtime: GeckoRuntime = GeckoRuntime.create(
        context,
        GeckoRuntimeSettings.Builder()
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
                    .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                    .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                    // Third-party cookies are kept but partitioned per site: tracking stops, sign-ins survive.
                    .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                    .queryParameterStrippingEnabled(true)
                    .build(),
            )
            .globalPrivacyControlEnabled(true)
            // uBlock and other add-ons get a process of their own. In ours, reading the filter lists held up every page,
            // and when it took over ten seconds the engine crashed the app while asking whether to stop it.
            .extensionsProcessEnabled(true)
            .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM)
            .aboutConfigEnabled(false)
            .consoleOutput(false)
            .build(),
    )

    /** Sites with a dark version show it when the app is dark. */
    fun shade(h: app.pineapple.ui.Hour) { runtime.settings.preferredColorScheme = when (h) { app.pineapple.ui.Hour.PHONE -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM; app.pineapple.ui.Hour.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT; app.pineapple.ui.Hour.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK } }
    init { shade(app.pineapple.ui.hour) }

    // After several crashes in a row the engine stops starting add-ons, which would leave pages without ad blocking.
    init {
        runtime.webExtensionController.setExtensionProcessDelegate(object : WebExtensionController.ExtensionProcessDelegate {
            override fun onDisabledProcessSpawning() { android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runtime.webExtensionController.enableExtensionProcessSpawning() }, 10_000) }
        })
    }

    // Lets pages say which of their files matter most, as Firefox does. The engine leaves it off for other apps.
    init { runtime.settings.setFetchPriorityEnabled(true) }

    var ublock by mutableStateOf<WebExtension?>(null)
        private set
    /** uBlock's own panel for the current page, while open. */
    var panel by mutableStateOf<GeckoSession?>(null)
        private set
    /** Opens a tab for an extension and returns its session, which the engine then opens. */
    var openTab: ((String) -> GeckoSession)? = null
    var onOptions: (() -> Unit)? = null
    /** How much a page should leave free below its end, in its own pixels. */
    var room = 0
    private var helper: WebExtension? = null
    private var action: WebExtension.Action? = null
    private val attached = HashMap<GeckoSession, Tab>()

    /** Completes when blocking is active, so the first page never loads unprotected, and when its videos can be reported. */
    val ready: GeckoResult<Void> = GeckoResult()
    private var starting = 2
    private fun started() { if (--starting == 0) ready.complete(null) }

    init {
        val controller = runtime.webExtensionController
        controller.ensureBuiltIn("resource://android/assets/helper/", "helper@pineapple.app").accept({ helper = it; it?.let(::hear); attached.forEach { (s, t) -> listen(s, t) }; started() }, { started() })
        controller.ensureBuiltIn("resource://android/assets/ublock/", "uBlock0@raymondhill.net").accept(
            { ext ->
                // Changing this restarts the extension, so it happens once, before any page opens.
                if (ext!!.metaData.allowedInPrivateBrowsing) blockerReady(ext)
                else controller.setAllowedInPrivateBrowsing(ext, true).accept({ blockerReady(it ?: ext) }, { blockerReady(ext) })
            },
            { started() },
        )
    }

    private fun blockerReady(ext: WebExtension) {
        ublock = ext
        ext.setActionDelegate(actions)
        ext.tabDelegate = object : WebExtension.TabDelegate {
            override fun onNewTab(source: WebExtension, details: WebExtension.CreateTabDetails): GeckoResult<GeckoSession>? = openTab?.let { GeckoResult.fromValue(it(details.url.orEmpty())) }
            override fun onOpenOptionsPage(source: WebExtension) { onOptions?.invoke() }
        }
        attached.forEach { (s, t) -> listen(s, t) }
        started()
    }

    /** Routes extension messages about [session] to its tab. Safe to call before the extensions load. */
    fun attach(session: GeckoSession, tab: Tab, onText: (String, String, List<String>) -> Unit, onSave: (Stream) -> Unit = {}, onIcon: (String) -> Unit) {
        attached[session] = tab
        saves[tab.id] = onSave
        icons[tab.id] = onIcon
        texts[tab.id] = onText
        listen(session, tab)
    }

    fun detach(session: GeckoSession) { attached.remove(session)?.let { icons.remove(it.id); saves.remove(it.id); texts.remove(it.id); it.port = null } }

    private val icons = HashMap<String, (String) -> Unit>()
    private val saves = HashMap<String, (Stream) -> Unit>()
    private val texts = HashMap<String, (String, String, List<String>) -> Unit>()

    private fun listen(session: GeckoSession, tab: Tab) {
        helper?.let { ext ->
            session.webExtensionController.setMessageDelegate(ext, object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    if (!port.sender.isTopLevel) return
                    tab.port = port
                    if (room > 0) port.postMessage(JSONObject().put("type", "room").put("height", room))
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, from: WebExtension.Port) {
                            val m = message as? JSONObject ?: return
                            if (m.optString("type") == "time" && tab.port == from) { tab.onTime?.invoke(m.optDouble("at", 0.0)); return }
                            if (m.optString("type") == "seen" || m.optString("type") == "acted") { if (tab.port == from) tab.onPilot?.invoke(m, from.sender.url); return }
                            val lines = m.optJSONArray("text") ?: return
                            // The address comes from the engine, not from the page.
                            if (tab.port == from) texts[tab.id]?.invoke(from.sender.url, m.optString("title"), List(lines.length()) { lines.optString(it) })
                        }
                        override fun onDisconnect(from: WebExtension.Port) { if (tab.port == from) tab.port = null }
                    })
                }
                override fun onMessage(app: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
                    val m = message as? JSONObject ?: return null
                    if (m.optString("type") == "speed") { if (sender.isTopLevel) tab.speed = "First paint %.1f s, finished %.1f s".format(m.optDouble("paint") / 1000, m.optDouble("done") / 1000); return null }
                    val url = m.optString("url").takeIf { it.startsWith("http") } ?: return null
                    when (m.optString("type")) {
                        "video" -> if (sender.isTopLevel) tab.video = stream(url, m)
                        "save" -> if (sender.isTopLevel) saves[tab.id]?.invoke(stream(url, m))
                        "icon" -> if (sender.isTopLevel) icons[tab.id]?.invoke(url)
                    }
                    return null
                }
            }, "pineapple")
        }
        ublock?.let { ext ->
            session.webExtensionController.setActionDelegate(ext, object : WebExtension.ActionDelegate {
                override fun onBrowserAction(e: WebExtension, s: GeckoSession?, a: WebExtension.Action) {
                    tab.blocked = a.badgeText.orEmpty()
                }
                override fun onTogglePopup(e: WebExtension, a: WebExtension.Action) = openPanel()
                override fun onOpenPopup(e: WebExtension, a: WebExtension.Action) = openPanel()
            })
        }
    }

    private fun stream(url: String, m: JSONObject): Stream {
        val h = m.optJSONObject("headers")
        return Stream(url, when (m.optString("kind")) { "hls" -> Stream.Kind.HLS; "dash" -> Stream.Kind.DASH; else -> Stream.Kind.FILE }, m.optBoolean("hdr"), h?.keys()?.asSequence()?.associateWith { h.optString(it) }.orEmpty())
    }

    private val actions = object : WebExtension.ActionDelegate {
        override fun onBrowserAction(e: WebExtension, s: GeckoSession?, a: WebExtension.Action) { action = a }
        override fun onTogglePopup(e: WebExtension, a: WebExtension.Action) = openPanel()
        override fun onOpenPopup(e: WebExtension, a: WebExtension.Action) = openPanel()
    }

    /** The helper's own line to the app, for what isn't about one page. */
    private var line: WebExtension.Port? = null
    private var turn = 0
    private var tor: JSONObject? = null
    private var torSet: (() -> Unit)? = null

    private fun hear(ext: WebExtension) = ext.setMessageDelegate(object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            line = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, from: WebExtension.Port) { if ((message as? JSONObject)?.optInt("turn") == turn) { torSet?.invoke(); torSet = null } }
                override fun onDisconnect(from: WebExtension.Port) { if (line == from) line = null }
            })
            tor?.let { port.postMessage(it) }
            port.postMessage(saver())
        }
    }, "pineapple")

    /** Whether videos in pages carry a download button. */
    var saveButton = true
        set(on) { field = on; line?.postMessage(saver()) }
    private fun saver() = JSONObject().put("type", "saver").put("on", saveButton)

    /** Sends private tabs through Tor at [port], or nowhere while it is 0. [done] runs once that is in force. */
    @OptIn(org.mozilla.geckoview.ExperimentalGeckoViewApi::class)
    fun routeTor(on: Boolean, port: Int, done: () -> Unit) {
        // Three ways a page could show the real address around a proxy.
        fun pref(name: String, value: Boolean) = org.mozilla.geckoview.GeckoPreferenceController.setGeckoPref(name, value, org.mozilla.geckoview.GeckoPreferenceController.PREF_BRANCH_USER)
        pref("media.peerconnection.ice.proxy_only_if_pbmode", on); pref("network.dns.disablePrefetch", on); pref("network.proxy.failover_direct", !on)
        torSet = done
        tor = JSONObject().put("type", "tor").put("on", on).put("port", port).put("turn", ++turn).also { line?.postMessage(it) }
    }

    /** Tells extensions which tab is in front, so uBlock's panel describes the right page. */
    fun setCurrent(session: GeckoSession, on: Boolean) = runtime.webExtensionController.setTabActive(session, on)

    fun showPanel() { action?.click() }

    fun closePanel() { panel?.close(); panel = null }

    fun openPanel(): GeckoResult<GeckoSession> {
        closePanel()
        val s = GeckoSession()
        s.contentDelegate = object : GeckoSession.ContentDelegate { override fun onCloseRequest(session: GeckoSession) = closePanel() }
        s.open(runtime)
        panel = s
        return GeckoResult.fromValue(s)
    }
}
