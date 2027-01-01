package app.pineapple.browser

import android.content.pm.PackageManager
import app.pineapple.core.AppLinks
import app.pineapple.core.Trail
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

// Links meant for other apps.

private val PAGE = Regex("^(https?|about|data|blob|javascript|moz-extension|view-source):", RegexOption.IGNORE_CASE)

/** Whether a page may go on to [uri], or an app takes it from here. */
internal fun Browser.follow(tab: Tab, uri: String, redirect: Boolean, gesture: Boolean): GeckoResult<AllowOrDeny> {
    val web = uri.startsWith("http://", true) || uri.startsWith("https://", true)
    if (!web && PAGE.containsMatchIn(uri)) return GeckoResult.allow()
    val now = SystemClock.elapsedRealtime()
    val from = Urls.host(tab.info.url)
    val tapped = gesture && !redirect
    if (tapped) tab.trail = Trail(from, now)
    val trail = tab.trail
    val after = !tapped && trail?.follows(redirect, now) == true
    val to = Urls.host(uri)
    val key = if (web) to else uri.substringBefore('?')
    val same = web && (AppLinks.sameSite(to, from) || AppLinks.sameSite(to, trail?.origin.orEmpty()))
    val private = tab.info.private
    when (AppLinks.decide(web, tapped, after, private, switches.appLinks.on, same, openedApps[key]?.let { now - it < 30_000 } == true)) {
        AppLinks.Do.LOAD -> return GeckoResult.allow()
        AppLinks.Do.OFFER -> { offerApp(tab, uri, to); return GeckoResult.allow() }
        AppLinks.Do.DROP -> return GeckoResult.deny()
        AppLinks.Do.ASK -> { appIntent(uri)?.let { (intent, fallback) -> enqueue(Ask.Message("Open another app?", uri.take(120), "Open", "Cancel", { launchApp(intent, fallback) }, {}, {})) } }
        AppLinks.Do.OPEN -> if (web) {
            val result = GeckoResult<AllowOrDeny>()
            scope.launch {
                val opened = openVerified(uri)
                if (opened) { openedApps[key] = now; tab.trail = null }
                result.complete(if (opened) AllowOrDeny.DENY else AllowOrDeny.ALLOW)
                if (opened) closeIfEmpty(tab)
            }
            return result
        } else appIntent(uri)?.let { (intent, fallback) -> openedApps[key] = now; tab.trail = null; launchApp(intent, fallback); if (fallback == null) closeIfEmpty(tab) }
    }
    return GeckoResult.deny()
}

/** `intent:` links are stripped so a page cannot target private app screens. */
private fun appIntent(uri: String): Pair<Intent, String?>? = runCatching {
    val intent = if (uri.startsWith("intent:")) Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply { component = null; selector = null; addCategory(Intent.CATEGORY_BROWSABLE) }
        else Intent(Intent.ACTION_VIEW, Uri.parse(uri))
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
    intent to intent.getStringExtra("browser_fallback_url")?.takeIf { it.startsWith("https://") }
}.getOrNull()

private fun Browser.launchApp(intent: Intent, fallback: String?) {
    runCatching { context.startActivity(intent) }.onFailure { if (fallback != null) navigate(fallback) else notice = "No app can open this link" }
}

/** The app that says this site is its own. Browsers, which take every address, don't count. */
private suspend fun Browser.claimant(uri: String): Pair<String, String>? = withContext(Dispatchers.IO) {
    runCatching {
        val pm = context.packageManager
        val all = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.GET_RESOLVED_FILTER)
        all.firstOrNull { it.activityInfo.packageName != context.packageName && (it.filter?.countDataAuthorities() ?: 0) > 0 }?.let { it.activityInfo.packageName to it.loadLabel(pm).toString() }
    }.getOrNull()
}

/** Offered once for each site, so reading on is never nagged. */
private fun Browser.offerApp(tab: Tab, uri: String, host: String) {
    if (host in offeredApps) return
    scope.launch {
        val (app, name) = claimant(uri) ?: return@launch
        if (tab !in tabs || !offeredApps.add(host)) return@launch
        offer("This link opens in $name too", "Open app") { launchApp(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null) }
    }
}

/** Opens only the app Android itself would pick for this address, never one that merely asks for it. */
private suspend fun Browser.openVerified(uri: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= 30) intent.addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT)
    else {
        val claims = withContext(Dispatchers.IO) { runCatching { context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER) }.getOrNull() }
        if (claims == null || claims.activityInfo.packageName == context.packageName || (claims.filter?.countDataAuthorities() ?: 0) == 0) return false
    }
    return runCatching { context.startActivity(intent) }.isSuccess
}
