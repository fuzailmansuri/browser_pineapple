package app.pineapple.hdr

import android.content.Context
import app.pineapple.core.worthKeeping
import java.security.MessageDigest

/** Where long videos were stopped. Kept by a hash of the address, never for a private tab. */
object Places {
    private const val MOST = 100
    private fun prefs(c: Context) = c.getSharedPreferences("places", Context.MODE_PRIVATE)
    /** Sites change the part after the question mark at every visit. */
    private fun key(address: String) = MessageDigest.getInstance("SHA-256").digest(address.substringBefore('?').toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    fun get(c: Context, address: String): Long? = prefs(c).getString(key(address), null)?.substringBefore('|')?.toLongOrNull()

    fun put(c: Context, address: String, at: Long, length: Long) {
        if (length <= 0) return
        val p = prefs(c)
        p.edit().apply {
            if (worthKeeping(at, length)) putString(key(address), "$at|${System.currentTimeMillis()}") else remove(key(address))
            val old = p.all.entries.sortedBy { (it.value as? String)?.substringAfter('|')?.toLongOrNull() ?: 0 }
            old.take(maxOf(0, old.size - MOST)).forEach { remove(it.key) }
        }.apply()
    }

    fun clear(c: Context) = prefs(c).edit().clear().apply()
}
