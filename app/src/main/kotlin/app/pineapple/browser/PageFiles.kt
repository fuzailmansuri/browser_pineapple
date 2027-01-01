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

// Whatever leaves a page as a file or opens in the player.

internal fun Browser.savePdf(tab: Tab) {
    val name = tab.info.title.ifEmpty { Urls.host(tab.info.url) }.take(80) + ".pdf"
    notice = "Making a PDF"
    tab.session?.saveAsPdf()?.accept({ pdf ->
        if (pdf != null) Transfers.start(context, Transfer(name) { Transfers.save(context, name, "application/pdf") { uri -> pdf.use { i -> context.contentResolver.openOutputStream(uri)!!.use { i.copyTo(it) } } } })
    }, { scope.launch { notice = "This page can't be saved as a PDF" } })
}

/** The whole page as one picture, not only what fits on the screen. */
internal fun Browser.savePicture(tab: Tab) {
    val from = view?.takeIf { it.session != null && it.session === tab.session } ?: return
    val name = tab.info.title.ifEmpty { Urls.host(tab.info.url) }.take(80) + ".png"
    fun failed() { scope.launch { notice = "This page is too long for one picture. Save it as a PDF instead" } }
    notice = "Making a picture"
    runCatching { from.captureFullPage() }.getOrNull()?.accept({ picture ->
        if (picture != null) Transfers.start(context, Transfer(name) { Transfers.save(context, name, "image/png") { uri -> context.contentResolver.openOutputStream(uri)!!.use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }; picture.recycle() } }) else failed()
    }, { failed() }) ?: failed()
}

/** Fetches with the engine's cookies, so images behind a sign-in still work. */
internal fun Browser.fetch(url: String, to: File, done: (Boolean) -> Unit) {
    val request = WebRequest.Builder(url).apply { current?.info?.url?.let(::referrer) }.build()
    GeckoWebExecutor(engine.runtime).fetch(request, cookies()).accept({ r ->
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { check(r!!.statusCode in 200..299); r.body!!.use { i -> to.outputStream().use { i.copyTo(it) } } }.isSuccess }
            done(ok)
        }
    }, { scope.launch { done(false) } })
}

/** A private page's downloads must never carry the normal sign-ins. */
internal fun Browser.cookies() = if (current?.info?.private == true) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE

internal fun Browser.download(url: String) {
    if (current?.info?.private == true && privacy.tor && !tor.ready) { notice = "Waiting for Tor"; return }
    GeckoWebExecutor(engine.runtime).fetch(WebRequest.Builder(url).apply { current?.info?.url?.let(::referrer) }.build(), cookies())
        .accept({ r -> scope.launch { if (r != null) save(r) } }, { scope.launch { notice = "Download failed" } })
}

internal fun Browser.openPhoto(url: String) {
    val file = File(context.cacheDir, "photo")
    fetch(url, file) { ok ->
        if (ok) context.startActivity(HdrActivity.photo(context, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else notice = "The picture could not be loaded"
    }
}

/** Plays the page's video in the native HDR player, from where the page had got to. */
internal fun Browser.playHdr(tab: Tab) {
    // The player and its downloads make their own connections, which Tor doesn't carry.
    if (tab.info.private && privacy.tor) { notice = "The player doesn't go through Tor. Play it in the page"; return }
    val stream = tab.video
    val id = YouTube.videoId(tab.info.url) ?: stream?.let { YouTube.videoId(it.url) }
    if (id == null && stream == null) { notice = "Start the video first, then try again"; return }
    PlaybackService.pause()
    scope.launch {
        val at = tab.port?.let { port ->
            withTimeoutOrNull(400) { suspendCancellableCoroutine { c -> tab.onTime = { t -> tab.onTime = null; if (c.isActive) c.resume(t) }; port.postMessage(JSONObject().put("type", "time")) } }
        }
        tab.onTime = null
        openVideo(VideoRequest(id, stream.takeIf { id == null }, tab.info.title, ((at ?: 0.0) * 1000).toLong(), tab.info.private, spaceOf().color))
    }
}

/** Saves a page's video without opening the player. More than one quality: asks which. */
internal fun Browser.savePageVideo(tab: Tab, from: Stream? = tab.video) {
    if (tab.info.private && privacy.tor) { notice = "Downloads don't go through Tor"; return }
    val id = YouTube.videoId(tab.info.url) ?: from?.let { YouTube.videoId(it.url) }
    // The page's own address stands for "nothing found".
    if (id == null && (from == null || from.url == tab.info.url && !isVideoName(from.url))) { notice = "Start the video first, then try again"; return }
    val title = tab.info.title.ifEmpty { "Video" }
    savingJob?.cancel(); exitFullScreen(); pageSave = Browser.PageSave(title)
    savingJob = scope.launch {
        runCatching { withContext(Dispatchers.IO) { (if (id != null) YouTubeClient.load(id) else Playable(title, from)).let { it to Saving.choices(it) } } }
            .onSuccess { (p, all) -> if (all.size == 1) { pageSave = null; keepVideo(p.title.ifEmpty { title }, all[0]) } else pageSave = Browser.PageSave(p.title.ifEmpty { title }, all) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; pageSave = Browser.PageSave(title, failed = (it as? java.io.IOException)?.message ?: "This video can't be downloaded") }
    }
}
internal fun Browser.keepVideo(title: String, c: app.pineapple.hdr.Choice) { pageSave = null; saveVideo(context, title, c); notice = "Downloading. ${c.label}" }
internal fun Browser.stopSaving() { savingJob?.cancel(); pageSave = null }
internal fun Browser.offerSave(s: Browser.PageSave) { pageSave = s }

internal fun Browser.openVideo(url: String) {
    PlaybackService.pause()
    val page = current?.info
    openVideo(VideoRequest(null, Stream(url, Stream.Kind.FILE, headers = page?.let { mapOf("Referer" to it.url) }.orEmpty()), page?.title.orEmpty(), 0, page?.private == true, spaceOf().color))
}

/** A link straight to a video the engine can't show. One the site means to be downloaded stays a download. */
internal fun Browser.isFilm(r: WebResponse): Boolean {
    fun header(n: String) = r.headers.entries.firstOrNull { it.key.equals(n, true) }?.value.orEmpty()
    return r.uri.startsWith("http") && !header("Content-Disposition").trim().startsWith("attachment", true) && (header("Content-Type").startsWith("video/", true) || isVideoName(r.uri))
}

internal fun Browser.openVideo(request: VideoRequest) {
    // Out of full screen first, so the page has its final size before the player closes and its surface is made again.
    exitFullScreen(); fullScreen = false
    context.startActivity(HdrActivity.video(context, request).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun Browser.save(r: WebResponse) {
    // A private file leaves nothing in the list. A tab opened in the background for this link counts too.
    val private = current?.info?.private == true || tabs.any { it.info.private && it.info.url == r.uri }
    val name = Transfers.receive(context, r, current?.info?.url, private) ?: run { notice = "This file could not be downloaded"; return }
    notice = "Downloading $name"
    askNotifications()
}

internal fun Browser.loadIcon(private: Boolean, page: String, icon: String) {
    val host = Urls.host(page)
    if (private || host.isEmpty() || host in icons) return
    val cache = iconDir.resolve(host)
    scope.launch {
        val hit = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(cache.path) }
        if (hit != null) icons[host] = hit else fetch(icon, cache) { ok ->
            scope.launch { withContext(Dispatchers.IO) { if (ok) BitmapFactory.decodeFile(cache.path) else null }?.let { icons[host] = it } }
        }
    }
}
