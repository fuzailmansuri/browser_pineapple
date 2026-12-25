package app.pineapple.browser

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Rules for private tabs: when they lock, when they burn, and what goes with them. */
class PrivateRules(private val context: Context, private val prefs: SharedPreferences, private val inPrivate: () -> Boolean) {
    /** On the private start page. New tabs opened from here are private. */
    var here by mutableStateOf(false)
    /** Private tabs are covered until the owner unlocks the phone's own way. */
    var locked by mutableStateOf(false)
    /** Goes up with every burn, to play the flames. */
    var burns by mutableIntStateOf(0)

    var locks by mutableStateOf(prefs.getBoolean("privateLock", true))
        private set
    fun chooseLocks(on: Boolean) { locks = on; prefs.edit().putBoolean("privateLock", on).apply() }

    /** Minutes away from the app after which private tabs burn. 0 is never. */
    var burnAfter by mutableIntStateOf(prefs.getInt("privateBurn", 0))
        private set
    fun chooseBurnAfter(minutes: Int) { burnAfter = minutes; prefs.edit().putInt("privateBurn", minutes).apply() }

    /** Private tabs go through Tor. */
    var tor by mutableStateOf(prefs.getBoolean("privateTor", false))
        private set
    fun chooseTor(on: Boolean) { tor = on; prefs.edit().putBoolean("privateTor", on).apply() }

    private var leftAt = 0L
    private val canLock get() = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun left() { leftAt = SystemClock.elapsedRealtime(); if (locks && canLock) locked = true }
    /** Whether the time away was long enough to burn. */
    fun returned(): Boolean = (leftAt > 0 && late(burnAfter, SystemClock.elapsedRealtime() - leftAt)).also { leftAt = 0 }

    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    /** When the last copy from a private tab was made. Only the time is kept, never the text. */
    private var copiedAt = 0L
    private val copies = ClipboardManager.OnPrimaryClipChangedListener { copiedAt = if (inPrivate()) clipboard.primaryClipDescription?.timestamp ?: 0 else 0 }
    /** Listens only while the app is in front, which is also the only time Android would say. */
    fun watchCopies(on: Boolean) { clipboard.removePrimaryClipChangedListener(copies); if (on) clipboard.addPrimaryClipChangedListener(copies) }
    /** Clears the clipboard only if what is on it came from a private tab. */
    fun wipeCopy(): Boolean {
        val mine = copiedAt > 0 && clipboard.primaryClipDescription?.timestamp == copiedAt
        copiedAt = 0
        if (mine) clipboard.clearPrimaryClip()
        return mine
    }

    companion object { fun late(minutes: Int, away: Long) = minutes > 0 && away >= minutes * 60_000L }
}
