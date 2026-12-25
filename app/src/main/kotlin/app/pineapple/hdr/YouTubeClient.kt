package app.pineapple.hdr

import app.pineapple.core.Caption
import app.pineapple.core.Stream
import app.pineapple.core.YouTube
import app.pineapple.core.YtFormat
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A video ready for the player: either a ready-made [stream] or a [manifest] built from separate tracks. */
class Playable(val title: String, val stream: Stream? = null, val manifest: String? = null, val hdr: Boolean = false, val formats: List<YtFormat> = emptyList())

/**
 * Asks YouTube for a video's streams the way its headset app does, since the website withholds HDR on phones.
 * How to ask was learned from yt-dlp (Unlicense) and NewPipe Extractor (GPL 3.0); see CREDITS.md.
 * Signed out: no account details are sent. YouTube can change this at any time.
 */
object YouTubeClient {
    const val AGENT = "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; en_US)"
    @Volatile private var visitor: String? = null

    /** Blocking. Throws [IOException] with a message fit to show. */
    fun load(id: String): Playable {
        val v = visitor ?: post("visitor_id", body(null)).optJSONObject("responseContext")?.optString("visitorData").orEmpty().ifEmpty { throw IOException("YouTube did not answer as expected") }.also { visitor = it }
        return parse(post("player", body(v).put("videoId", id).put("contentCheckOk", true).put("racyCheckOk", true)))
    }

    fun parse(r: JSONObject): Playable {
        val status = r.optJSONObject("playabilityStatus")
        // Shown as it is, not worked around by posing as a new visitor.
        if (status?.optString("status") == "LOGIN_REQUIRED" && "bot" in status.optString("reason")) throw IOException("YouTube asked for a sign-in to check you're not a bot. This player is signed out, so it can't answer. It often works on a second try.")
        if (status?.optString("status") != "OK") throw IOException(status?.optString("reason").orEmpty().ifEmpty { "YouTube won't play this video here" })
        val data = r.optJSONObject("streamingData") ?: throw IOException("YouTube sent no video")
        val details = r.optJSONObject("videoDetails")
        val title = details?.optString("title").orEmpty()
        val formats = data.optJSONArray("adaptiveFormats").objects().filter(::wanted).mapNotNull(::format)
        val live = details?.optBoolean("isLive") == true
        if (!live && formats.any { it.video } && formats.any { !it.video }) {
            val length = data.optJSONArray("adaptiveFormats").objects().maxOf { it.optString("approxDurationMs").toLongOrNull() ?: 0 }
            return Playable(title, manifest = YouTube.manifest(formats, length, captions(r)), hdr = formats.any { it.hdr }, formats = formats)
        }
        val hls = data.optString("hlsManifestUrl").ifEmpty { throw IOException("YouTube sent no video this player can open") }
        return Playable(title, Stream(hls, Stream.Kind.HLS, headers = mapOf("User-Agent" to AGENT)))
    }

    /** The original soundtrack at its natural loudness, not dubs or levelled versions. */
    private fun wanted(f: JSONObject) = !f.optBoolean("isDrc") && f.optJSONObject("audioTrack")?.optBoolean("audioIsDefault") != false

    private fun format(f: JSONObject): YtFormat? {
        fun range(k: String) = f.optJSONObject(k)?.let { it.optString("start") + "-" + it.optString("end") }
        val type = f.optString("mimeType")
        val transfer = when (f.optJSONObject("colorInfo")?.optString("transferCharacteristics")) { "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084" -> 16; "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67" -> 18; else -> 1 }
        return YtFormat(
            f.optInt("itag"), f.optString("url").ifEmpty { return null }, type.substringBefore(';'), type.substringAfter("codecs=\"", "").substringBefore('"'), f.optInt("bitrate"),
            range("initRange") ?: return null, range("indexRange") ?: return null, f.optInt("width"), f.optInt("height"), f.optInt("fps", 30), transfer, f.optString("audioSampleRate").toIntOrNull() ?: 0,
            f.optString("contentLength").toLongOrNull() ?: 0,
        )
    }

    private fun captions(r: JSONObject) = r.optJSONObject("captions")?.optJSONObject("playerCaptionsTracklistRenderer")?.optJSONArray("captionTracks").objects().mapNotNull { t ->
        val name = t.optJSONObject("name")?.let { n -> n.optString("simpleText").ifEmpty { n.optJSONArray("runs").objects().joinToString("") { it.optString("text") } } }.orEmpty()
        val url = t.optString("baseUrl").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
        Caption(t.optString("languageCode"), name.ifEmpty { t.optString("languageCode") }, url.replace(Regex("&fmt=[^&]*"), "") + "&fmt=vtt")
    }

    private fun JSONArray?.objects() = if (this == null) emptyList() else List(length()) { getJSONObject(it) }

    private fun body(visitor: String?): JSONObject {
        val client = JSONObject(mapOf("clientName" to "VISIONOS", "clientVersion" to "1.04", "clientScreen" to "WATCH", "platform" to "MOBILE", "deviceMake" to "Apple", "deviceModel" to "RealityDevice17,1", "osName" to "visionOS", "osVersion" to "26.6.0.23O770", "hl" to "en", "utcOffsetMinutes" to 0))
        if (visitor != null) client.put("visitorData", visitor)
        return JSONObject().put("context", JSONObject().put("client", client))
    }

    private fun post(path: String, body: JSONObject): JSONObject {
        val c = URL("https://youtubei.googleapis.com/youtubei/v1/$path?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("User-Agent", AGENT); c.setRequestProperty("X-Goog-Api-Format-Version", "2")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) throw IOException("YouTube refused the request (${c.responseCode})")
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }
}
