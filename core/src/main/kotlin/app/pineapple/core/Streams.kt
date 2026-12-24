package app.pineapple.core

/** A video the native player can open. [headers] are what the page's own request carried. */
data class Stream(val url: String, val kind: Kind, val hdr: Boolean = false, val headers: Map<String, String> = emptyMap()) {
    enum class Kind { FILE, HLS, DASH }

    /** Cookies go only to the host they were sent to; other hosts named inside a playlist get the harmless ones. */
    fun headersFor(host: String?): Map<String, String> = if (host != null && host.equals(hostOf(url), true)) headers else headers.filterKeys { it.lowercase() in SHARED }

    companion object {
        private val SHARED = setOf("user-agent", "referer", "origin", "accept-language")
        private fun hostOf(url: String) = runCatching { java.net.URI(url.substringBefore('?')).host }.getOrNull()
    }
}

/** One of YouTube's separate picture or sound tracks, with the byte ranges a player needs to seek in it. */
data class YtFormat(
    val itag: Int, val url: String, val mime: String, val codecs: String, val bitrate: Int, val init: String, val index: String,
    val width: Int = 0, val height: Int = 0, val fps: Int = 0, val transfer: Int = 1, val sampleRate: Int = 0, val size: Long = 0,
) {
    val video get() = mime.startsWith("video/")
    val hdr get() = transfer == 16 || transfer == 18

    /** The full VP9 form, so a phone's decoder is asked about 10-bit colour rather than plain VP9. */
    val fullCodecs get() = if (codecs != "vp9.2") codecs else "vp09.02.${if (height > 1440) "51" else if (height > 1080) "50" else "41"}.10.01.09.${transfer}.09.00"
}

/** Subtitles in one language. */
class Caption(val language: String, val label: String, val url: String)

object YouTube {
    private val ID = Regex("[A-Za-z0-9_-]{11}")

    fun videoId(url: String): String? {
        val host = Urls.host(url)
        if (host != "youtu.be" && host != "youtube.com" && host != "m.youtube.com") return null
        val path = url.substringAfter("://").substringAfter('/')
        val id = when {
            path.startsWith("watch") -> path.substringAfter('?', "").substringBefore('#').split('&').firstOrNull { it.startsWith("v=") }?.drop(2)
            path.startsWith("shorts/") -> path.removePrefix("shorts/")
            path.startsWith("embed/") -> path.removePrefix("embed/")
            host == "youtu.be" -> path
            else -> null
        }
        return id?.let { ID.matchAt(it, 0)?.value }
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

    /** A DASH manifest over YouTube's tracks: only the HDR pictures when there are any, else the ordinary ones. */
    fun manifest(formats: List<YtFormat>, durationMs: Long, captions: List<Caption> = emptyList()): String {
        val pictures = formats.filter { it.video }.let { all -> all.filter { it.hdr }.ifEmpty { all } }
        val sets = (pictures + formats.filter { !it.video }).distinctBy { it.itag }.groupBy { it.mime to it.codecs.substringBefore('.').take(4) }.values
        return buildString {
            append("""<?xml version="1.0"?><MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" minBufferTime="PT2S" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" mediaPresentationDuration="PT${durationMs / 1000}.${"%03d".format(durationMs % 1000)}S"><Period>""")
            sets.forEach { set ->
                append("""<AdaptationSet mimeType="${set[0].mime}" subsegmentAlignment="true">""")
                set.sortedBy { it.bitrate }.forEach { f ->
                    append("""<Representation id="${f.itag}" codecs="${f.fullCodecs}" bandwidth="${f.bitrate}"""")
                    if (f.video) append(""" width="${f.width}" height="${f.height}" frameRate="${f.fps}"""") else if (f.sampleRate > 0) append(""" audioSamplingRate="${f.sampleRate}"""")
                    append("""><BaseURL>${f.url.replace("&", "&amp;")}</BaseURL><SegmentBase indexRange="${f.index}"><Initialization range="${f.init}"/></SegmentBase></Representation>""")
                }
                append("</AdaptationSet>")
            }
            captions.forEachIndexed { i, c ->
                append("""<AdaptationSet contentType="text" mimeType="text/vtt" lang="${xml(c.language)}"><Label>${xml(c.label)}</Label><Representation id="cc$i" bandwidth="256"><BaseURL>${xml(c.url)}</BaseURL></Representation></AdaptationSet>""")
            }
            append("</Period></MPD>")
        }
    }
}

/** Whether a codec string names 10-bit colour, which HDR needs. Sites often label their HDR renditions only this way. */
fun isTenBit(codecs: String?): Boolean = codecs.orEmpty().split(',').map { it.trim() }.any { c ->
    val p = c.split('.')
    when (p[0]) {
        "hvc1", "hev1" -> p.getOrNull(1) == "2"
        "vp09" -> p.getOrNull(1) == "02" && p.getOrNull(3) == "10"
        "av01" -> p.getOrNull(3) == "10"
        "vp9" -> p.getOrNull(1) == "2"
        "dvh1", "dvhe", "dav1" -> true
        else -> false
    }
}
