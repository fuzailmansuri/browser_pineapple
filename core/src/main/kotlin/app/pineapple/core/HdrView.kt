package app.pineapple.core

/**
 * What is known about HDR in the HDR view. Null means not known yet, or not reported by this phone or site.
 * [page] is what the web engine itself tells pages; [stream] is the playing video's transfer function; [peak] is the
 * brightest pixel in the window, where 1 is ordinary white.
 */
data class HdrStatus(
    val screen: Boolean, val on: Boolean = true, val page: Boolean? = null, val decodes: Boolean? = null, val offered: Boolean? = null,
    val stream: String? = null, val size: String? = null, val headroom: Float? = null, val peak: Float? = null,
) {
    val streamIsHdr get() = stream == "pq" || stream == "smpte2084" || stream == "hlg" || stream == "arib-std-b67"
    val headline get() = when {
        !screen -> "This screen doesn't report HDR support"
        !on -> "HDR is off, for comparison"
        streamIsHdr && (peak ?: 0f) > 1.05f -> "Playing in HDR"
        streamIsHdr -> "HDR video is playing, but HDR output isn't confirmed"
        decodes == false -> "The web engine can't decode YouTube's HDR format"
        offered == true -> "HDR is offered. Choose an HDR quality in the player"
        offered == false -> "YouTube lists no HDR quality for this video"
        stream != null -> "This video is playing in SDR"
        else -> "Waiting for a video"
    }
    val detail get() = "Engine ${word(page)}, decoder ${word(decodes)}, offered ${word(offered)}, video ${stream ?: "unknown"}${size?.let { " $it" } ?: ""}, screen ${times(headroom)}, output ${times(peak)}"
    private fun word(b: Boolean?) = when (b) { true -> "yes"; false -> "no"; null -> "unknown" }
    private fun times(f: Float?) = f?.let { "%.1fx".format(java.util.Locale.ROOT, it) } ?: "unknown"
}

/** The most common ad servers, for the HDR view, where uBlock Origin cannot run. */
object AdHosts {
    private val hosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com", "amazon-adsystem.com", "adnxs.com", "criteo.com", "criteo.net",
        "taboola.com", "outbrain.com", "pubmatic.com", "rubiconproject.com", "openx.net", "casalemedia.com", "adsrvr.org", "scorecardresearch.com", "moatads.com", "smartadserver.com",
    )
    fun blocks(host: String): Boolean {
        var h = host.lowercase()
        while (true) { if (h in hosts) return true; h = h.substringAfter('.', "").ifEmpty { return false } }
    }
}
