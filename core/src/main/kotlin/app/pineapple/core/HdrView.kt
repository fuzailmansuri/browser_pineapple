package app.pineapple.core

/** What is known about HDR in the HDR view. Null means not known yet, or not offered by this Android version. */
data class HdrStatus(val screen: Boolean, val page: Boolean?, val decodes: Boolean?, val headroom: Float?) {
    val headline get() = when {
        !screen -> "This screen doesn't report HDR support"
        page == null -> "Checking HDR…"
        !page -> "Android's web engine isn't offering HDR here"
        decodes == false -> "The web engine can't decode YouTube's HDR format"
        else -> "HDR is available. Choose an HDR quality in the player"
    }
    val detail get() = "Screen ${word(screen)}, page ${word(page)}, decoder ${word(decodes)}, brightness " + (headroom?.let { "%.1fx".format(java.util.Locale.ROOT, it) } ?: "unknown")
    private fun word(b: Boolean?) = when (b) { true -> "yes"; false -> "no"; null -> "unknown" }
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
