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

// Spaces.

/** Moves to a space without loading anything, for looking through several. [settle] opens its last tab. */
internal fun Browser.lookAt(id: String) {
    if (id == space) return
    switchSpace(id, home = true)
    waiting = tabs.find { it.id == lastTab[id] }
}
internal fun Browser.settle() { waiting?.takeIf { current == null && it in tabs }?.let(::select); waiting = null }

/** With [home], stays on the space's home instead of going back to its last tab. */
internal fun Browser.switchSpace(id: String, home: Boolean = false) {
    if (id == space) return
    waiting = null
    current?.session?.setActive(false)
    space = id
    current = null
    if (!home) tabs.find { it.id == lastTab[id] }?.let(::select)
    save()
}

internal fun Browser.addSpace(name: String, color: Int, ownLogins: Boolean) {
    val s = Space(Browser.newId(), name.ifBlank { "Space ${spaces.size + 1}" }, color, ownLogins)
    spaces.add(s)
    switchSpace(s.id)
}

internal fun Browser.editSpace(id: String, name: String, color: Int) {
    val at = spaces.indexOfFirst { it.id == id }
    spaces[at] = spaces[at].copy(name = name.ifBlank { spaces[at].name }, color = color)
    save()
}

internal fun Browser.removeSpace(id: String) {
    if (spaces.size == 1) return
    val gone = spaceOf(id)
    if (space == id) switchSpace(spaces.first { it.id != id }.id)
    closeAll(tabs.filter { it.info.space == id })
    closed.removeAll { it.first.space == id }
    favorites.remove(id)
    homes.filterValues { it == id }.keys.forEach { chooseHome(it, null) }
    spaces.remove(gone)
    if (gone.ownLogins) engine.runtime.storageController.clearDataForSessionContext(id)
    save()
}
