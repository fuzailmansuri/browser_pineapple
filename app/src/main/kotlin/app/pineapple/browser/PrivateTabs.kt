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

// Private tabs and Tor.

/** Turns Tor on or off for private tabs. Open ones start again, so no page is half in the open. */
internal fun Browser.chooseTor(on: Boolean) {
    privacy.chooseTor(on)
    val open = privateTabs().filter { it.session != null }
    open.forEach { sleep(it, true) }
    if (on) startTor() else { tor.stop(); held.clear(); engine.routeTor(false, 0) {} }
    current?.takeIf { it in open }?.let { wake(it); it.session?.setActive(true); engine.setCurrent(it.session!!, true) }
}

/** Closed first, opened when ready: at no moment can a private page go out in the open. */
internal fun Browser.startTor() {
    if (tor.progress != null) return
    engine.routeTor(true, 0) {}
    tor.start { engine.routeTor(true, tor.port) { scope.launch { held.toList().also { held.clear() }.forEach { it() } } } }
}

internal fun Browser.viaTor(tab: Tab, load: () -> Unit) {
    if (!tab.info.private || !privacy.tor) return load()
    if (tor.ready) return load()
    startTor()
    held += load
}

internal fun Browser.startPrivate() { home(); privacy.here = true }

/** Closes every private tab, in every space, with everything it stored and anything copied from it. */
internal fun Browser.burn() {
    val all = privateTabs()
    if (current?.info?.private == true) home()
    val copied = privacy.wipeCopy()
    privacy.locked = false
    if (all.isEmpty()) { privacy.here = false; return }
    privacy.burns++
    dismiss(all)
    if (copied) notice += ". Clipboard cleared"
    privacy.here = false
}

/** Moves a normal page to a private tab and takes it out of history. Its sign-in, if any, stays behind in the normal tab's cookies. */
internal fun Browser.makePrivate(tab: Tab) {
    val url = tab.info.url
    closeAll(listOf(tab))
    closed.removeAll { it.first.id == tab.id }
    scope.launch { withContext(Dispatchers.IO) { store.forget(url) }; refreshVisits() }
    open(url, true)
    notice = "Now private, and out of your history"
}

/** Opens a private page as a normal one, on request. */
internal fun Browser.keep(tab: Tab) {
    val url = tab.info.url
    closeAll(listOf(tab))
    open(url)
}
