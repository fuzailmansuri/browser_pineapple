package app.pineapple.browser

import org.mozilla.geckoview.TranslationsController
import android.graphics.drawable.Icon
import android.content.pm.ShortcutManager
import android.content.pm.ShortcutInfo
import org.mozilla.geckoview.GeckoRuntimeSettings
import androidx.compose.runtime.mutableFloatStateOf
import app.pineapple.Transfers
import app.pineapple.Transfer
import kotlin.coroutines.resume
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import app.pineapple.hdr.VideoRequest
import app.pineapple.core.YouTube
import app.pineapple.core.isVideoName
import app.pineapple.core.Stream
import android.Manifest
import android.app.ActivityManager
import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import app.pineapple.core.Shortcut
import android.os.SystemClock
import app.pineapple.PlaybackService
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pineapple.core.Favorite
import app.pineapple.core.Space
import app.pineapple.core.Suggest
import app.pineapple.core.TabInfo
import app.pineapple.core.Tabs
import app.pineapple.core.Names
import app.pineapple.core.Urls
import app.pineapple.core.Visit
import app.pineapple.hdr.HdrActivity
import app.pineapple.hdr.Playable
import app.pineapple.hdr.Saving
import app.pineapple.hdr.YouTubeClient
import app.pineapple.hdr.saveVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.util.UUID

// Engine sessions: waking, sleeping, what a page reports, and crashes.

internal fun Browser.settings(tab: Tab) = GeckoSessionSettings.Builder()
    .usePrivateMode(tab.info.private)
    .contextId(tab.identity ?: tab.info.space.takeIf { spaceOf(it).ownLogins })
    .useTrackingProtection(true)
    .suspendMediaWhenInactive(false)
    .build()

internal fun Browser.wake(tab: Tab) {
    if (tab.session != null) return
    val s = GeckoSession(settings(tab))
    tab.session = s
    connect(tab, s)
    leaveRoom()
    s.open(engine.runtime)
    // Waiting for uBlock only matters for the very first page after launch.
    engine.ready.accept({
        if (tab.session == s) allowScripts(s, tab.info.url)
        viaTor(tab) { if (tab.session == s) tab.state?.let(s::restoreState) ?: s.loadUri(tab.info.url) }
    }, {})
}

internal fun Browser.sleep(tab: Tab, keepState: Boolean) {
    val s = tab.session ?: return
    tab.session = null
    tab.painted = false
    tab.release()
    tab.video = null
    if (!keepState) tab.state = null
    engine.detach(s)
    if (s.isOpen) s.close()
}

internal fun Browser.sleepExcess(max: Int) = tabs.filter { it.session != null && it != current && !it.info.private && !PlaybackService.isPlaying(it.session) }.sortedByDescending { it.info.lastUsed }.drop(max - 1).forEach { sleep(it, true) }

/** Keeps the page on screen while the next one loads, so moving between pages never flashes. */
internal fun Browser.hold(tab: Tab) {
    // The page underneath hasn't drawn yet, so the picture already up is still the right one.
    if (tab.held != null) { tab.hold(); return }
    val from = view?.takeIf { tab == current && tab.painted && tab.shown && it.session != null && it.session === tab.session } ?: return
    val done = tab.hold()
    runCatching { from.capturePixels() }.getOrNull()?.accept({ done(it) }, { done(null) })
    // Nothing may come of the load: a download, or a link inside the page.
    scope.launch { delay(400); if (!tab.started) tab.release() }
}

/** Refreshes the current tab's preview. The engine copies the pixels in the background. */

internal fun Browser.capture() {
    val tab = current ?: return
    val from = view?.takeIf { it.session != null && it.session === tab.session && tab.painted && tab.shown && tab.progress == 1f } ?: return
    runCatching { from.capturePixels() }.getOrNull()?.accept({ full ->
        if (full != null) scope.launch {
            previews[tab.id] = withContext(Dispatchers.Default) {
                val w = 540
                val small = Bitmap.createScaledBitmap(full, w, maxOf(1, full.height * w / full.width), true)
                small.copy(Bitmap.Config.RGB_565, false).also { small.recycle(); full.recycle() }
            }
            if (tab !in tabs) previews.remove(tab.id)
            // Kept on disk so the app opens on a picture of the page. Private tabs leave nothing behind.
            else if (!tab.info.private) previews[tab.id]?.let { p -> withContext(Dispatchers.IO) { runCatching { shot(tab.id).outputStream().use { p.compress(Bitmap.CompressFormat.JPEG, 82, it) } } } }
        }
    }, {})
}

internal fun Browser.connect(tab: Tab, s: GeckoSession) {
    engine.attach(s, tab, { url, title, text -> onText(tab, url, title, text) }, { stream -> savePageVideo(tab, stream) }) { icon -> loadIcon(tab.info.private, tab.info.url, icon) }
    s.promptDelegate = PagePrompts({ enqueue(it) }, { host })
    s.permissionDelegate = PagePermissions(this)
    s.mediaSessionDelegate = PlaybackService.Watcher(context, tab.info.private, ::askNotifications)
    s.progressDelegate = object : GeckoSession.ProgressDelegate {
        override fun onPageStart(session: GeckoSession, url: String) {
            // The engine opens every tab on an empty page first. That is not something to show.
            tab.empty = url == "about:blank"
            tab.progress = 0.05f; tab.video = null; tab.speed = null; tab.changes = 0; tab.text = null; tab.language = null; tab.offered = false; tab.translated = false; tab.started = true
        }
        override fun onProgressChange(session: GeckoSession, progress: Int) { tab.progress = progress / 100f }
        override fun onPageStop(session: GeckoSession, success: Boolean) {
            tab.progress = 1f
            val turn = tab.ended()
            // Some pop-ups are written into the empty page itself.
            if (tab.empty && tab.opener != null) scope.launch { delay(1500); if (tab.empty && tab.session == session) tab.painted = true }
            // A cancelled load may be making way for the next one, which starts right after.
            scope.launch { delay(400); if (!tab.started) tab.release(turn) }
            scope.launch { delay(500); if (tab == current) capture() }
        }
        override fun onSecurityChange(session: GeckoSession, info: GeckoSession.ProgressDelegate.SecurityInformation) { tab.secure = info.isSecure }
        override fun onSessionStateChange(session: GeckoSession, state: GeckoSession.SessionState) { tab.state = state; save() }
    }
    s.navigationDelegate = object : GeckoSession.NavigationDelegate {
        override fun onLocationChange(session: GeckoSession, url: String?, perms: List<GeckoSession.PermissionDelegate.ContentPermission>, gesture: Boolean) {
            if (url == null || url == "about:blank") return
            // Moving within a page starts no load, and has nothing to wait for.
            if (tab.started) {
                val turn = tab.commit()
                // Very slow pages are shown as they are rather than leaving the old one up.
                scope.launch { delay(2500); if (turn != null) tab.release(turn); if (tab.session == session) tab.painted = true }
            }
            tab.info = tab.info.copy(url = url)
            tab.landed = true
            // Going back or forward doesn't ask first.
            if (allowScripts(session, url)) session.reload()
            if (!tab.info.private && tab in tabs && url.startsWith("http")) scope.launch(Dispatchers.IO) { store.visit(url, System.currentTimeMillis()) }
            save()
        }
        override fun onCanGoBack(session: GeckoSession, can: Boolean) { tab.canGoBack = can }
        override fun onCanGoForward(session: GeckoSession, can: Boolean) { tab.canGoForward = can }
        override fun onLoadRequest(session: GeckoSession, r: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny>? {
            if (!r.isRedirect && r.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT && r.uri.startsWith("http")) hold(tab)
            if (r.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT && r.uri.startsWith("http")) allowScripts(session, r.uri)
            return follow(tab, r.uri, r.isRedirect, r.hasUserGesture)
        }
        // Sign-in pop-ups arrive here and must keep their link to the page that opened them.
        override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
            val s2 = GeckoSession(settings(tab))
            val child = newTab(uri, tab.info.private, s2, tab.id)
            child.identity = tab.identity
            child.trail = tab.trail
            selectOnceOpen(child, s2)
            return GeckoResult.fromValue(s2)
        }
        override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String> = GeckoResult.fromValue(errorPage(uri.orEmpty(), error))
    }
    // Lets pages show which links have been opened before, with or without a tracking code. Pages themselves can't read it.
    if (!tab.info.private) s.historyDelegate = object : GeckoSession.HistoryDelegate {
        override fun onVisited(session: GeckoSession, url: String, last: String?, flags: Int): GeckoResult<Boolean> = GeckoResult.fromValue(flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL != 0)
        override fun getVisited(session: GeckoSession, urls: Array<String>): GeckoResult<BooleanArray> = GeckoResult<BooleanArray>().also { r ->
            scope.launch { r.complete(withContext(Dispatchers.IO) { runCatching { val plain = store.visited(urls); val clean = store.visited(Array(urls.size) { Urls.clean(urls[it]) }); BooleanArray(urls.size) { plain[it] || clean[it] } }.getOrDefault(BooleanArray(urls.size)) }) }
        }
    }
    s.translationsSessionDelegate = object : TranslationsController.SessionTranslation.Delegate {
        override fun onOfferTranslate(session: GeckoSession) { tab.offered = true }
        override fun onTranslationStateChange(session: GeckoSession, state: TranslationsController.SessionTranslation.TranslationState?) {
            val found = state?.detectedLanguages
            tab.language = found?.docLangTag?.takeIf { found.isDocLangTagSupported == true && it != found.userLangTag }
            found?.userLangTag?.let { tab.myLanguage = it }
            tab.translated = state?.requestedTranslationPair != null && state.error == null
        }
    }
    s.scrollDelegate = object : GeckoSession.ScrollDelegate {
        override fun onScrollChanged(session: GeckoSession, x: Int, y: Int) {
            scrolled = android.os.SystemClock.uptimeMillis()
            if (look == app.pineapple.ui.Look.MATERIAL || tab != current) return
            if (y <= 0) { small = false; turned = 0; return }
            // Measured from where the scrolling last changed direction, so a trembling finger changes nothing.
            if (small && y > turned || !small && y < turned) turned = y
            if (!small && y - turned > 160) { small = true; turned = y } else if (small && turned - y > 90) { small = false; turned = y }
        }
    }
    s.contentDelegate = object : GeckoSession.ContentDelegate {
        private var naming: Job? = null
        override fun onFirstComposite(session: GeckoSession) { tab.shown = true }
        override fun onTitleChange(session: GeckoSession, title: String?) {
            tab.info = tab.info.copy(title = title.orEmpty())
            val url = tab.info.url
            // Some pages change their title every second.
            naming?.cancel()
            if (!tab.info.private && !title.isNullOrEmpty()) naming = scope.launch { delay(400); withContext(Dispatchers.IO) { store.title(url, title) }; refreshVisits() }
        }
        override fun onFirstContentfulPaint(session: GeckoSession) = tab.drawn()
        override fun onFullScreen(session: GeckoSession, on: Boolean) { if (tab == current) fullScreen = on }
        override fun onCloseRequest(session: GeckoSession) = close(tab)
        override fun onContextMenu(session: GeckoSession, x: Int, y: Int, e: GeckoSession.ContentDelegate.ContextElement) {
            val image = e.srcUri.takeIf { e.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE }
            val video = e.srcUri.takeIf { e.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO && it?.startsWith("http") == true }
            if (e.linkUri != null || image != null || video != null) menu = LinkMenu(e.linkUri, image, video)
        }
        override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
            val store = addons
            if (store != null && !tab.info.private && Addons.isAddon(response.uri, response.headers)) { response.body?.close(); scope.launch { store.installFrom(response.uri) } }
            else if (isFilm(response)) { response.body?.close(); scope.launch { menu = LinkMenu(null, null, response.uri) } }
            else scope.launch { save(response); closeIfEmpty(tab) }
        }
        override fun onCrash(session: GeckoSession) = revive(tab)
        override fun onKill(session: GeckoSession) = revive(tab)
    }
}

/** Android may kill a page's process. The visible tab comes straight back; others wait until opened. */
internal fun Browser.revive(tab: Tab) {
    sleep(tab, true)
    if (tab != current || !onScreen) return
    val now = SystemClock.elapsedRealtime()
    val again = tab.crashed > 0 && now - tab.crashed < 60_000
    tab.crashed = now
    if (!again) return bringBack(tab)
    // Starting it over and over would only drain the battery.
    offer("This page keeps crashing", "Try again") { if (tab == current && tab.session == null) bringBack(tab) }
}
/** A tab opened only to fetch a file, or to hand over to an app, has nothing to show and closes itself. */
internal fun Browser.closeIfEmpty(tab: Tab) {
    if (tab.landed || tab !in tabs || !switches.closeEmpty.on) return
    close(tab)
    // Bringing it back would only start the download again.
    closed.removeAll { it.first.id == tab.id }
}
internal fun Browser.bringBack(tab: Tab) { wake(tab); tab.session?.let { it.setActive(true); engine.setCurrent(it, true) } }

internal fun Browser.enqueue(a: Ask) { if (ask == null) ask = a else asks.add(a) }

internal fun Browser.errorPage(uri: String, e: WebRequestError): String {
    val (title, text) = if (e.code == WebRequestError.ERROR_HTTPS_ONLY) "This site has no secure version" to "Private tabs open only secure (HTTPS) pages, and so do all tabs when that is on in Settings, under Privacy." else when (e.category) {
        WebRequestError.ERROR_CATEGORY_SECURITY -> "This connection is not safe" to "The site's certificate is not valid, so someone could be reading what you send. Pineapple did not open it."
        WebRequestError.ERROR_CATEGORY_NETWORK -> "Can't reach this site" to "Check your connection, then try again."
        WebRequestError.ERROR_CATEGORY_URI -> "Can't find this site" to "Check the address for typing mistakes."
        WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "This site is dangerous" to "It has been reported for stealing information or installing harmful software."
        else -> "This page didn't load" to "Try again in a moment."
    }
    val html = """<!doctype html><meta name=viewport content="width=device-width"><meta name=color-scheme content="light dark"><style>body{font:17px/1.5 system-ui;margin:0;min-height:90vh;display:flex;flex-direction:column;justify-content:center;padding:32px}h1{font-size:28px;line-height:1.2;margin:0 0 8px}p{margin:0;opacity:.7}</style><h1>$title</h1><p>$text</p><p style="margin-top:16px">${android.text.TextUtils.htmlEncode(Urls.host(uri))}</p>""" +
        if (uri.startsWith("http")) """<a href="${android.text.TextUtils.htmlEncode(uri)}" style="align-self:start;margin-top:24px;padding:14px 24px;border-radius:28px;background:#ffc93c;color:#2b2100;font-weight:600;text-decoration:none">Try again</a>""" else ""
    return "data:text/html;charset=utf-8;base64," + Base64.encodeToString(html.toByteArray(), Base64.NO_WRAP)
}
