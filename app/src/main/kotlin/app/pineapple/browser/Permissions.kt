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

// What pages ask the phone for.

internal class PagePermissions(private val browser: Browser) : GeckoSession.PermissionDelegate {
    private fun allowed(permission: String) = browser.context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

    override fun onAndroidPermissionsRequest(s: GeckoSession, permissions: Array<String>?, callback: GeckoSession.PermissionDelegate.Callback) {
        val h = browser.host
        if (h == null || permissions == null) callback.reject() else h.requestPermissions(permissions) { if (it) callback.grant() else callback.reject() }
    }

    override fun onContentPermissionRequest(s: GeckoSession, p: GeckoSession.PermissionDelegate.ContentPermission): GeckoResult<Int> {
        val allow = GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
        val deny = GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        val site = Urls.host(p.uri)
        val question = when (p.permission) {
            // Muted autoplay is how sites show animations; protected playback is how Netflix and Spotify work.
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE, GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS,
            GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> return GeckoResult.fromValue(allow)
            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "$site wants to know your location"
            GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "${Urls.host(p.thirdPartyOrigin.orEmpty())} wants to use your sign-in on $site"
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS, GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> "$site wants to connect to devices on your network"
            else -> return GeckoResult.fromValue(deny)
        }
        val r = GeckoResult<Int>()
        browser.enqueue(Ask.Message(question, "", "Allow", "Don't allow", { r.complete(allow) }, { r.complete(deny) }, { r.complete(deny) }))
        return r
    }

    override fun onMediaPermissionRequest(s: GeckoSession, uri: String, video: Array<GeckoSession.PermissionDelegate.MediaSource>?, audio: Array<GeckoSession.PermissionDelegate.MediaSource>?, callback: GeckoSession.PermissionDelegate.MediaCallback) {
        val wants = listOfNotNull("camera".takeIf { !video.isNullOrEmpty() }, "microphone".takeIf { !audio.isNullOrEmpty() })
        val needed = listOfNotNull(Manifest.permission.CAMERA.takeIf { !video.isNullOrEmpty() }, Manifest.permission.RECORD_AUDIO.takeIf { !audio.isNullOrEmpty() }).toTypedArray()
        browser.enqueue(Ask.Message("${Urls.host(uri)} wants to use your ${wants.joinToString(" and ")}", "", "Allow", "Don't allow", {
            browser.host?.requestPermissions(needed) {
                // Android may allow one and refuse the other, and the page gets only what was allowed.
                val camera = video?.firstOrNull()?.takeIf { allowed(Manifest.permission.CAMERA) }
                val microphone = audio?.firstOrNull()?.takeIf { allowed(Manifest.permission.RECORD_AUDIO) }
                if (camera == null && microphone == null) callback.reject() else callback.grant(camera, microphone)
            } ?: callback.reject()
        }, callback::reject, callback::reject))
    }
}
