package app.pineapple.hdr

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Sponsor messages spoken inside a YouTube video, as marked by the SponsorBlock community. */
object Skips {
    /** Only the first four characters of the video's hash are sent, which thousands of videos share. */
    fun load(id: String): List<LongRange> {
        val hash = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val c = URL("https://sponsor.ajay.app/api/skipSegments/${hash.take(4)}?category=sponsor&category=selfpromo&category=interaction").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 6000
            return if (c.responseCode == 200) parse(c.inputStream.bufferedReader().use { it.readText() }, id) else emptyList()
        } finally { c.disconnect() }
    }

    fun parse(json: String, id: String): List<LongRange> {
        val all = JSONArray(json)
        val video = (0 until all.length()).map(all::getJSONObject).firstOrNull { it.optString("videoID") == id } ?: return emptyList()
        val parts = video.getJSONArray("segments")
        return (0 until parts.length()).map { parts.getJSONObject(it) }.filter { it.optString("actionType", "skip") == "skip" }
            .map { it.getJSONArray("segment").let { s -> (s.getDouble(0) * 1000).toLong()..(s.getDouble(1) * 1000).toLong() } }.filter { it.last - it.first > 1000 }
    }
}
