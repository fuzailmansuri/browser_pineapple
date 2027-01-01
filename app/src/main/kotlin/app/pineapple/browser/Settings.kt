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

// Saved choices, search suggestions and the update check.

/** Adds, changes or, without [new], removes one. A word already in use moves to the new one. */
internal fun Browser.changeShortcut(old: Shortcut?, new: Shortcut?) {
    shortcuts = shortcuts.filter { it != old && !it.word.equals(new?.word, true) } + listOfNotNull(new)
    prefs.edit().putString("shortcuts", JSONArray(shortcuts.map { JSONObject().put("word", it.word).put("name", it.name).put("to", it.template) }).toString()).apply()
}

internal fun Browser.chooseSearch(e: SearchEngine) { searchEngine = e; prefs.edit().putString("search", e.name).apply() }

internal fun Browser.chooseTextSize(size: Float) { textSize = size; prefs.edit().putFloat("text", size).apply(); applySettings() }

internal fun Browser.chooseHttpsOnly(on: Boolean) { httpsOnly = on; prefs.edit().putBoolean("https", on).apply(); applySettings() }

internal fun Browser.chooseSaveButton(on: Boolean) { saveButton = on; prefs.edit().putBoolean("saveButton", on).apply(); if (started) engine.saveButton = on }

internal fun Browser.chooseDns(to: PrivateDns) { dns = to; prefs.edit().putString("dns", to.name).apply(); applySettings() }

internal fun Browser.applySettings() {
    if (!started) return
    engine.runtime.settings.setAutomaticFontSizeAdjustment(false).setFontSizeFactor(context.resources.configuration.fontScale * textSize)
        .setAllowInsecureConnections(if (httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE)
    // Falls back to the phone's own look-ups, or hotel and train sign-in pages would never open.
    // Left alone until chosen, because the address stays set once written.
    dns.address?.let { engine.runtime.settings.setTrustedRecursiveResolverUri(it) }
    engine.runtime.settings.setTrustedRecursiveResolverMode(if (dns.address == null) GeckoRuntimeSettings.TRR_MODE_OFF else GeckoRuntimeSettings.TRR_MODE_FIRST)
}

internal suspend fun Browser.suggestions(query: String) = withContext(Dispatchers.Default) {
    val now = System.currentTimeMillis()
    store.suggest(query, now, 20) ?: Suggest.rank(query, visits, now, 20)
}

internal fun Browser.chooseHour(h: app.pineapple.ui.Hour) {
    app.pineapple.ui.hour = h; prefs.edit().putString("hour", h.name).apply()
    // From Android 12 the phone remembers it for this app, so the opening screen and pages follow too.
    if (android.os.Build.VERSION.SDK_INT >= 31) context.getSystemService(android.app.UiModeManager::class.java)?.setApplicationNightMode(when (h) { app.pineapple.ui.Hour.PHONE -> android.app.UiModeManager.MODE_NIGHT_AUTO; app.pineapple.ui.Hour.LIGHT -> android.app.UiModeManager.MODE_NIGHT_NO; app.pineapple.ui.Hour.DARK -> android.app.UiModeManager.MODE_NIGHT_YES })
    if (started) engine.shade(h); host?.recolor()
}
internal fun Browser.chooseLook(l: app.pineapple.ui.Look) { look = l; prefs.edit().putString("look", l.name).apply(); if (started) leaveRoom() }
internal fun Browser.leaveRoom() { engine.room = if (look == app.pineapple.ui.Look.MATERIAL) 0 else 56 }

internal fun Browser.chooseWebSuggestions(on: Boolean) { webSuggestions = on; prefs.edit().putBoolean("webSuggest", on).apply() }

/** What the search engine suggests. Sent without cookies, and never for an address. The caller must not ask from a private tab. */
internal suspend fun Browser.webSuggestions(query: String): List<String> {
    if (!webSuggestions || !started || Urls.fromInput(query, "").isNotEmpty() || Urls.shortcut(query, shortcuts) != null) return emptyList()
    val text = ask(searchEngine.suggest.replace("%s", java.net.URLEncoder.encode(query, "UTF-8"))) ?: return emptyList()
    return parseSuggestions(text).filter { !it.equals(query, true) }.distinct().take(5)
}

/** A small anonymous request. Null on any failure. */
internal suspend fun Browser.ask(url: String): String? = withTimeoutOrNull(4000) {
    val r = suspendCancellableCoroutine { c ->
        GeckoWebExecutor(engine.runtime).fetch(WebRequest(url), GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).accept({ if (c.isActive) c.resume(it) }, { if (c.isActive) c.resume(null) })
    }
    withContext(Dispatchers.IO) { runCatching { r?.body?.use { b -> b.readNBytesUpTo(200_000).takeIf { r.statusCode == 200 }?.toString(Charsets.UTF_8) } }.getOrNull() }
}

internal fun Browser.chooseUpdates(on: Boolean) { looksForUpdates = on; prefs.edit().putBoolean("looksForUpdates", on).apply() }

internal fun Browser.checkForUpdate(asked: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!asked && !looksForUpdates) return
    if (!asked && now - prefs.getLong("updateCheck", 0) < 24 * 60 * 60 * 1000L) return
    prefs.edit().putLong("updateCheck", now).apply()
    scope.launch {
        val tag = ask("https://api.github.com/repos/$REPO/releases/latest")?.let { runCatching { JSONObject(it).getString("tag_name") }.getOrNull() }
        when {
            tag != null && newer(tag, version) -> { update = tag; notice = "Pineapple ${tag.removePrefix("v")} is out. Get it in Settings" }
            asked -> notice = if (tag == null) "No published version found" else "You have the latest version"
        }
    }
}
internal fun Browser.openUpdate() = open("https://github.com/$REPO/releases/latest")

/** [suggest] answers with JSON: the query, then a list of searches. */
enum class SearchEngine(val label: String, val template: String, val suggest: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s", "https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://duckduckgo.com/ac/?type=list&q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s", "https://search.brave.com/api/suggest?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s", "https://api.bing.com/osjson.aspx?query=%s"),
}

internal fun parseShortcuts(json: String): List<Shortcut>? = runCatching { JSONArray(json).let { a -> (0 until a.length()).map(a::getJSONObject).map { Shortcut(it.getString("word"), it.getString("name"), it.getString("to")) } } }.getOrNull()

private const val REPO = "fuzailmansuri/browser_pineapple"

internal fun parseSuggestions(json: String): List<String> = runCatching { JSONArray(json).getJSONArray(1).let { a -> (0 until a.length()).map(a::getString) } }.getOrDefault(emptyList())

/** Compares version numbers part by part, so 0.10 is newer than 0.9. */
internal fun newer(tag: String, than: String): Boolean {
    fun parts(v: String) = Regex("\\d+").findAll(v).map { it.value.toIntOrNull() ?: 0 }.toList()
    val a = parts(tag); val b = parts(than)
    for (i in 0 until maxOf(a.size, b.size)) { val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
    return false
}

private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) { val n = read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
    return out.toByteArray()
}

/** uBlock Origin ships this list but leaves it off. The address is the one in its own catalogue, so it is switched on instead of added twice. */
internal const val COOKIE_LIST = "https://ublockorigin.github.io/uAssets/thirdparties/easylist-cookies.txt"

enum class PrivateDns(val label: String, val address: String?) {
    PHONE("Same as phone", null),
    CLOUDFLARE("Cloudflare", "https://cloudflare-dns.com/dns-query"),
    QUAD9("Quad9", "https://dns.quad9.net/dns-query"),
    MULLVAD("Mullvad", "https://dns.mullvad.net/dns-query"),
}
