package app.pineapple.core

object Urls {
    private val TRACKING = setOf(
        "fbclid", "gclid", "gbraid", "wbraid", "dclid", "msclkid", "yclid", "twclid", "ttclid", "igshid", "igsh",
        "mc_eid", "mc_cid", "_hsenc", "_hsmi", "mkt_tok", "vero_id", "oly_enc_id", "oly_anon_id", "s_cid", "srsltid",
    )
    private val SCHEME = Regex("^(https?://|about:|view-source:).*", RegexOption.IGNORE_CASE)
    private val HOSTLIKE = Regex("""^([\w-]+\.)+[a-zA-Z][\w-]+(:\d+)?([/?#].*)?$|^localhost(:\d+)?([/?#].*)?$|^\d{1,3}(\.\d{1,3}){3}(:\d+)?([/?#].*)?$""")

    /** Drops known tracking parameters and leaves every other byte of the URL untouched. */
    fun clean(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val hash = url.indexOf('#', q).let { if (it < 0) url.length else it }
        val parts = url.substring(q + 1, hash).split('&')
        val kept = parts.filter { val k = it.substringBefore('=').lowercase(); k !in TRACKING && !k.startsWith("utm_") }
        if (kept.size == parts.size) return url
        return url.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + url.substring(hash)
    }

    /** Address-bar input to URL: explicit URLs pass, host-like text gets https, the rest is a search. */
    fun fromInput(input: String, searchTemplate: String): String {
        val text = input.trim()
        return when {
            SCHEME.matches(text) -> text
            ' ' !in text && HOSTLIKE.matches(text) -> {
                val local = text.startsWith("localhost") || text[0].isDigit()
                (if (local) "http://" else "https://") + text
            }
            else -> searchTemplate.replace("%s", java.net.URLEncoder.encode(text, "UTF-8"))
        }
    }

    /** Host without a leading `www.`, for display and matching. */
    fun host(url: String): String {
        if ("://" !in url) return ""
        return url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.")
    }
}
