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

// What one site may do and keeps.

internal fun Browser.permissions(tab: Tab, done: (List<GeckoSession.PermissionDelegate.ContentPermission>) -> Unit) {
    if (!started) return
    engine.runtime.storageController.getPermissions(tab.info.url, tab.identity ?: tab.info.space.takeIf { spaceOf(it).ownLogins }, tab.info.private).accept({ done(it.orEmpty()) }, {})
}

internal fun Browser.permit(tab: Tab, p: GeckoSession.PermissionDelegate.ContentPermission, on: Boolean) {
    engine.runtime.storageController.setPermission(p, if (on) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
    tab.session?.reload()
}

internal fun Browser.chooseScripts(tab: Tab, on: Boolean) {
    val host = Urls.host(tab.info.url)
    scriptless = if (on) scriptless - host else scriptless + host
    prefs.edit().putStringSet("scriptless", scriptless).apply()
    if (tab.session?.let { allowScripts(it, tab.info.url) } == true) tab.session?.reload()
}
/** The engine's switch is for a whole tab, so it is set again for each site. True when it changed. */
internal fun Browser.allowScripts(session: GeckoSession, url: String): Boolean {
    val allow = !url.startsWith("http") || Urls.host(url) !in scriptless
    if (session.settings.allowJavascript == allow) return false
    session.settings.allowJavascript = allow
    return true
}

internal fun Browser.chooseFleeting(host: String, on: Boolean) { fleeting = if (on) fleeting + host else fleeting - host; prefs.edit().putStringSet("fleeting", fleeting).apply() }

/** Notes the sites to forget. The wait leaves time to undo; the note is kept so that closing the app doesn't cancel it. */
internal fun Browser.leave(hosts: List<String>) {
    // Read from the settings because this also runs while the browser is still being set up.
    val chosen = prefs.getStringSet("fleeting", null).orEmpty()
    val going = hosts.filter { it in chosen }.toSet()
    if (going.isEmpty()) return
    prefs.edit().putStringSet("leaving", prefs.getStringSet("leaving", null).orEmpty() + going).apply()
    scope.launch { delay(30_000); forgetLeft() }
}
internal fun Browser.forgetLeft() {
    val going = prefs.getStringSet("leaving", null).orEmpty().toSet()
    if (!started || going.isEmpty()) return
    prefs.edit().remove("leaving").apply()
    (going - tabs.map { Urls.host(it.info.url) }.toSet()).filter { it in fleeting }.forEach { engine.runtime.storageController.clearDataFromBaseDomain(it, StorageController.ClearFlags.ALL) }
}

internal fun Browser.forgetSite(tab: Tab) {
    val host = Urls.host(tab.info.url)
    forgetArchivedSite(host)
    engine.runtime.storageController.clearDataFromBaseDomain(host, StorageController.ClearFlags.ALL).accept({ scope.launch { notice = "Data for $host deleted"; reload() } }, { scope.launch { notice = "The data could not be deleted" } })
}
