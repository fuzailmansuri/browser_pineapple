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

// Links, page actions, history and what is kept from pages.

internal fun Browser.chooseHome(host: String, to: String?) { homes = if (to == null) homes - host else homes + (host to to); prefs.edit().putStringSet("homes", homes.map { "${it.key}|${it.value}" }.toSet()).apply() }

/** Moves to the space chosen for the address another app sent, if there is one and it still exists. */
internal fun Browser.goHome(input: String): Boolean {
    val home = spaces.find { it.id == homes[Urls.host(input)] } ?: return false
    if (home.id != space) { space = home.id; notice = "Opened in ${home.name}" }
    return true
}
/** A link or search from another app. */
internal fun Browser.openSent(input: String) {
    val before = current?.id
    goHome(input)
    open(input)
    current?.let { it.fromApp = true; it.before = before }
}

/** Searches for words chosen on a page, beside it: going back returns to the page. */
internal fun Browser.searchFor(words: String, from: Tab) {
    val text = words.trim().replace(Regex("\\s+"), " ").take(300)
    if (text.isEmpty()) return
    select(newTab(searchEngine.template.replace("%s", java.net.URLEncoder.encode(text, "UTF-8")), from.info.private, opener = from.id).also { if (from.info.private) it.identity = from.identity })
}

internal fun Browser.peek(link: String) {
    val here = current ?: return
    endPeek(false)
    val tab = Tab(TabInfo(Browser.newId(), space, Urls.clean(link), private = here.info.private, lastUsed = System.currentTimeMillis()))
    if (here.info.private) tab.identity = here.identity
    tab.opener = here.id
    wake(tab)
    tab.session?.setActive(true)
    peeking = tab
}

internal fun Browser.endPeek(keep: Boolean) { keeping = keep; peeking = null }

/** The sheet has let go of the page, so it can move to the main view or be closed. */
internal fun Browser.peeked(tab: Tab) {
    if (!keeping) return sleep(tab, false)
    keeping = false
    tabs.add(tab)
    if (!tab.info.private && tab.info.url.startsWith("http")) scope.launch(Dispatchers.IO) { store.visit(tab.info.url, System.currentTimeMillis()); store.title(tab.info.url, tab.info.title) }
    select(tab)
}

internal fun Browser.copy(text: String, note: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(note, text))
    // Newer Android shows its own message.
    if (Build.VERSION.SDK_INT < 33) notice = "$note copied"
}

internal fun Browser.navigate(input: String) {
    val tab = current ?: return open(input)
    tab.session?.loadUri(Urls.clean(Urls.fromInput(input, searchEngine.template, shortcuts))) ?: open(input)
}

/** Tabs in this space that look finished. */
internal fun Browser.clutter(): List<Tab> = Tabs.clutter(tabs.map { it.info }, space, current?.id, System.currentTimeMillis()).let { ids -> tabs.filter { it.id in ids } }

internal fun Browser.clearToday(id: String = space) = list(id).let { all -> dismiss(all.filter { !it.info.pinned }, if (all.any { it.info.pinned }) ". Pinned tabs stay" else "") }

internal fun Browser.reopen() {
    val (info, state) = closed.removeLastOrNull() ?: return
    val tab = Tab(info.copy(space = info.space.takeIf { id -> spaces.any { it.id == id } } ?: space)).also { it.state = state }
    tabs.add(tab)
    select(tab)
}

/** Puts the page on the phone's home screen, if the launcher allows it. */
internal fun Browser.pinToHome(tab: Tab) {
    val manager = context.getSystemService(ShortcutManager::class.java)
    val open = Intent(Intent.ACTION_VIEW, Uri.parse(tab.info.url)).setClassName(context, "app.pineapple.MainActivity")
    val icon = icons[Urls.host(tab.info.url)]?.let(Icon::createWithBitmap) ?: Icon.createWithResource(context, app.pineapple.R.mipmap.ic_launcher)
    val name = tab.info.title.ifEmpty { Urls.host(tab.info.url) }.take(40)
    val asked = manager.isRequestPinShortcutSupported && runCatching { manager.requestPinShortcut(ShortcutInfo.Builder(context, tab.info.url).setShortLabel(name).setIcon(icon).setIntent(open).build(), null) }.getOrDefault(false)
    if (!asked) notice = "This launcher doesn't allow it"
}

internal fun Browser.home() { privacy.here = false; current?.session?.setActive(false); current = null; save() }

internal fun Browser.pin(all: List<Tab>, on: Boolean) { all.forEach { it.info = it.info.copy(pinned = on) }; save() }
internal fun Browser.togglePin(tab: Tab) { tab.info = tab.info.copy(pinned = !tab.info.pinned); save() }

internal fun Browser.toggleFavorite(tab: Tab) {
    val all = favorites[tab.info.space].orEmpty()
    val there = all.any { it.url == tab.info.url }
    favorites[tab.info.space] = if (there) all.filter { it.url != tab.info.url } else all + Favorite(tab.info.url, tab.info.title.ifEmpty { Urls.host(tab.info.url) })
    save()
}

internal fun Browser.isFavorite(tab: Tab) = favorites[tab.info.space].orEmpty().any { it.url == tab.info.url }

internal fun Browser.openFavorite(f: Favorite) = tabs.find { it.info.space == space && Urls.host(it.info.url) == Urls.host(f.url) && !it.info.private }?.let(::select) ?: open(f.url)

// Page actions

internal fun Browser.forward() { current?.let { hold(it); it.session?.goForward() } }

internal fun Browser.reload() { current?.let { hold(it); it.session?.reload() } }

internal fun Browser.back(): Boolean = when {
    fullScreen -> { exitFullScreen(); true }
    current?.canGoBack == true -> { current?.let { hold(it); it.session?.goBack() }; true }
    current?.fromApp == true && switches.backToApp.on -> { current?.let(::backToApp); true }
    current?.opener != null -> { current?.let(::close); true }
    else -> false
}

/** Closes the page another app sent and shows that app again. Pineapple is left as it was. */
private fun Browser.backToApp(tab: Tab) {
    close(tab)
    val was = tabs.find { it.id == tab.before }
    if (was != null) select(was) else home()
    host?.leave()
}

internal fun Browser.exitFullScreen() { if (fullScreen) current?.session?.exitFullScreen() }

internal fun Browser.toggleDesktop(tab: Tab) {
    tab.desktop = !tab.desktop
    tab.session?.let {
        it.settings.userAgentMode = if (tab.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        it.settings.viewportMode = if (tab.desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        it.reload()
    }
}

internal fun Browser.saveLater(tab: Tab) {
    val text = tab.text
    if (tab.info.private || text.isNullOrBlank()) return
    keepLater(listOf(Later(tab.info.url, tab.info.title, text)) + later.filter { it.url != tab.info.url })
    notice = "Saved to read later, offline too"
}
internal fun Browser.removeLater(l: Later) = keepLater(later - l)
internal fun Browser.keepLater(all: List<Later>) { later = all; scope.launch(writing) { laterFile.save(all) } }

/** Without a [title], removes it. */
internal fun Browser.editFavorite(space: String, f: Favorite, title: String?, url: String) {
    favorites[space] = favorites[space].orEmpty().mapNotNull { if (it != f) it else title?.let { t -> Favorite(Urls.fromInput(url, "").ifEmpty { f.url }, t.ifBlank { Urls.host(f.url) }) } }
    save()
}
internal fun Browser.firstFavorite(space: String, f: Favorite) { favorites[space] = listOf(f) + (favorites[space].orEmpty() - f); save() }

// Translation happens on the phone. Only the language files are downloaded, once each.

internal fun Browser.translate(tab: Tab) {
    val t = tab.session?.sessionTranslation ?: return
    val from = tab.language ?: return
    notice = "Translating on this phone. A new language takes a moment to download"
    tab.offered = false
    t.translate(from, tab.myLanguage, TranslationsController.SessionTranslation.TranslationOptions.Builder().downloadModel(true).build())
        .accept({ tab.translated = true }, { scope.launch { notice = "This page could not be translated" } })
}

internal fun Browser.showOriginal(tab: Tab) { tab.session?.sessionTranslation?.restoreOriginalPage()?.accept({ tab.translated = false }, {}) }

/** Called as the search bar opens, so the first key typed already finds everything. */
internal suspend fun Browser.warmSuggestions() = withContext(Dispatchers.Default) { store.warmSuggestions() }

/** Opens a connection to where the user is probably going, or to the search engine, so the page starts sooner. */
internal fun Browser.preconnect(url: String?) { if (started) runCatching { GeckoWebExecutor(engine.runtime).speculativeConnect(url ?: searchEngine.template.replace("%s", "")) } }

internal fun Browser.clearBrowsingData() {
    scope.launch(Dispatchers.IO) { store.clearHistory(); shotDir.listFiles()?.forEach { it.delete() }; app.pineapple.hdr.Places.clear(context) }
    visits = emptyList()
    closed.clear()
    forgetArchived(archived)
    // Not SITE_DATA: that would sign the user out everywhere.
    engine.runtime.storageController.clearData(StorageController.ClearFlags.ALL_CACHES)
    notice = "History and cache cleared"
}

internal fun Browser.signOutEverywhere() {
    engine.runtime.storageController.clearData(StorageController.ClearFlags.SITE_DATA)
    notice = "Signed out of all sites"
    current?.session?.reload()
}

internal fun Browser.rememberPages(on: Boolean) { remembers = on; prefs.edit().putBoolean("remember", on).apply() }

internal fun Browser.onText(tab: Tab, url: String, title: String, passages: List<String>) {
    tab.text = passages.joinToString("\n")
    if (tab.info.private || tab !in tabs || !remembers || !url.startsWith("http")) return
    val port = tab.port
    scope.launch {
        val fresh = withContext(Dispatchers.IO) { runCatching { store.remember(url, title, passages, System.currentTimeMillis()) }.getOrDefault(emptyList()) }
        if (fresh.isEmpty() || port == null || tab.port != port) return@launch
        port.postMessage(JSONObject().put("type", "fresh").put("at", JSONArray(fresh)))
        tab.changes = fresh.size
    }
}

/** Marks what is new and moves to the next piece of it. */
internal fun Browser.nextChange(tab: Tab) { tab.port?.postMessage(JSONObject().put("type", "next")) }

internal suspend fun Browser.searchText(query: String, limit: Int = 20): List<Found> = withContext(Dispatchers.IO) { runCatching { store.search(query, limit) }.getOrDefault(emptyList()) }

/** Hands the page's text to Coconut, whose assistant runs on this phone. */
internal fun Browser.askCoconut(tab: Tab) {
    val text = tab.text ?: run { notice = "This page has no text to read yet"; return }
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage("app.coconut").putExtra(Intent.EXTRA_SUBJECT, tab.info.title).putExtra(Intent.EXTRA_TEXT, text.take(20_000)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { notice = "Install Coconut to ask your own offline AI" }
}

internal suspend fun Browser.findVisits(query: String): List<Visit> = withContext(Dispatchers.IO) { store.findVisits(query, 20_000) }

/** Brings in Chrome's history, and its bookmarks as the favorites of a space of their own. */
internal fun Browser.importChrome() {
    val host = host ?: return
    host.pickFiles(arrayOf("*/*"), false, false) { files ->
        val file = files.firstOrNull()?.path?.let(::File) ?: return@pickFiles
        notice = "Importing. A big history can take a minute"
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ChromeData(context.cacheDir).apply { read(file); store.addVisits(visits.values) } }.also { file.parentFile?.deleteRecursively() } }
            result.onSuccess { d ->
                if (d.bookmarks.isNotEmpty()) {
                    val into = spaces.find { it.name == "Chrome" } ?: Space(Browser.newId(), "Chrome", 4).also { spaces.add(it) }
                    favorites[into.id] = (favorites[into.id].orEmpty() + d.bookmarks.values).distinctBy { it.url }
                    save()
                }
                refreshVisits()
                notice = listOfNotNull(d.visits.size.takeIf { it > 0 }?.let { "$it pages of history" }, d.bookmarks.size.takeIf { it > 0 }?.let { "$it bookmarks in the Chrome space" }).joinToString(" and ", "Imported ")
            }.onFailure { notice = (it as? java.io.IOException)?.message ?: "That file couldn't be read" }
        }
    }
}

internal fun Browser.move(restore: Boolean) {
    flush()
    context.startActivity(Intent(context, app.pineapple.MoveActivity::class.java).putExtra("restore", restore).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun Browser.forget(v: Visit) { visits = visits - v; scope.launch(Dispatchers.IO) { store.forget(v.url) } }

internal fun Browser.endFind() { current?.session?.finder?.clear() }

/** uBlock's own page for adding a list, already pointed at the one for cookie notices. */
internal fun Browser.hideCookieNotices() { engine.ublock?.metaData?.baseUrl?.let { show(newTab(it + "asset-viewer.html?url=" + java.net.URLEncoder.encode(COOKIE_LIST, "UTF-8") + "&title=Cookie+notices&subscribe=1", false)) } }
internal fun Browser.blockerSettings() { engine.ublock?.metaData?.optionsPageUrl?.let { show(newTab(it, false)) } }
