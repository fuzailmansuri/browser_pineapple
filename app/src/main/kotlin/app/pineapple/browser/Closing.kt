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

// Choosing, closing and bringing back tabs.

fun Browser.select(tab: Tab) {
    privacy.here = false
    waiting = null
    if (peeking != null) endPeek(false)
    exitFullScreen()
    if (tab != current && tab.session != null) reveal(tab)
    current?.takeIf { it != tab }?.fromApp = false
    current?.takeIf { it != tab }?.session?.let { it.setActive(false); engine.setCurrent(it, false) }
    tab.info = tab.info.copy(lastUsed = System.currentTimeMillis())
    current = tab
    space = tab.info.space
    lastTab[space] = tab.id
    wake(tab)
    tab.session?.let { it.setActive(true); engine.setCurrent(it, true) }
    sleepExcess(maxLive)
    save()
}

/** Covers a live tab with its last picture until the engine has put it on screen, or for a moment if it never says so. */
internal fun Browser.reveal(tab: Tab) {
    tab.shown = false
    scope.launch { delay(500); tab.shown = true }
}

fun Browser.swipe(step: Int): Boolean {
    val next = Tabs.neighbour(tabs.map { it.info }, space, current?.id, step) ?: return false
    select(tabs.first { it.id == next.id })
    return true
}

/** Closes on the user's request, with a way back. */
fun Browser.dismiss(closing: List<Tab>, note: String = "") {
    val gone = closing.filter { it in tabs }
    if (gone.isEmpty()) return
    val was = current
    val kept = gone.filter { !it.info.private }.map { Triple(tabs.indexOf(it), it.info, it.state) }
    val stopped = gone.filter { it.info.private }.sumOf { it.blocked.toIntOrNull() ?: 0 }
    closeAll(gone)
    // Private tabs are gone for good: a way back would mean something was kept.
    if (kept.isEmpty()) { notice = (if (gone.size == 1) "Private tab erased" else "${gone.size} private tabs erased") + if (stopped > 0) ". $stopped ads and trackers blocked" else ""; return }
    offer((if (gone.size == 1) "Tab closed" else "${gone.size} tabs closed") + note) {
        closed.removeAll { c -> kept.any { it.second.id == c.first.id } }
        kept.sortedBy { it.first }.forEach { (at, info, state) -> tabs.add(at.coerceIn(0, tabs.size), Tab(info).also { it.state = state }) }
        if (current?.id != was?.id) tabs.find { it.id == was?.id }?.let(::select)
        save()
    }
}

fun Browser.close(tab: Tab) = closeAll(listOf(tab))

/** Takes every tab away first and only then opens a neighbour, so closing many never loads any of them. */
internal fun Browser.closeAll(gone: List<Tab>) {
    closed.addAll(gone.filter { !it.info.private && it.info.url.startsWith("http") }.map { it.info to it.state })
    while (closed.size > 50) closed.removeAt(0)
    val shown = current?.takeIf { it in gone }
    val order = shown?.let { list(it.info.space) }.orEmpty()
    val at = order.indexOf(shown)
    if (shown != null) { exitFullScreen(); fullScreen = false; current = null }
    tabs.removeAll(gone)
    val ended = gone.mapNotNull { it.identity }.toSet() - tabs.mapNotNull { it.identity }.toSet()
    gone.forEach { previews.remove(it.id); sleep(it, keepState = false) }
    if (privateTabs().isEmpty()) {
        privacy.locked = false
        // Files picked for a private page go with the last private tab.
        if (gone.any { it.info.private }) scope.launch(Dispatchers.IO) { File(context.cacheDir, "uploads-private").deleteRecursively() }
    }
    if (started) ended.forEach(engine.runtime.storageController::clearDataForSessionContext)
    if (ended.isNotEmpty()) scope.launch(Dispatchers.IO) { File(context.cacheDir, "photo").delete() }
    scope.launch(Dispatchers.IO) { gone.forEach { shot(it.id).delete() } }
    leave(gone.filter { !it.info.private }.map { Urls.host(it.info.url) })
    if (shown != null) {
        // After closing several, go home. After closing one, go to the page it came from or the one beside it.
        val next = if (gone.size > 1) null else tabs.find { it.id == shown.opener } ?: order.getOrNull(at + 1) ?: order.getOrNull(at - 1)
        if (next != null) select(next)
    }
    save()
}
