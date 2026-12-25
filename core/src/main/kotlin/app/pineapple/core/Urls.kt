package app.pineapple.core

/** A search engine reached by typing its [word] first. */
data class Shortcut(val word: String, val name: String, val template: String) {
    companion object {
        /** Starts with a mark, so no ordinary search is ever sent somewhere unexpected. People can add words of their own. */
        val STARTERS = listOf(
            Shortcut("!w", "Wikipedia", "https://en.wikipedia.org/w/index.php?search=%s"),
            Shortcut("!yt", "YouTube", "https://m.youtube.com/results?search_query=%s"),
            Shortcut("!maps", "Google Maps", "https://www.google.com/maps/search/%s"),
            Shortcut("!gh", "GitHub", "https://github.com/search?q=%s"),
            Shortcut("!r", "Reddit", "https://www.reddit.com/search/?q=%s"),
        )

        /** Null with a reason to show when it can't work. */
        fun problem(word: String, template: String): String? = when {
            word.isBlank() || word.trim().any { it.isWhitespace() } -> "The shortcut must be one word"
            !template.trim().startsWith("https://") && !template.trim().startsWith("http://") || Urls.host(template.trim()).isEmpty() -> "The address must start with https://"
            "%s" !in template -> "Put %s where the search words go"
            "%s" in template.substringAfter("://").substringBefore('/') -> "%s can't be part of the site's name"
            else -> null
        }
    }
}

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
    fun fromInput(input: String, searchTemplate: String, shortcuts: List<Shortcut> = emptyList()): String {
        val text = input.trim()
        shortcut(text, shortcuts)?.let { (to, words) -> return to.template.replace("%s", encode(words).replace("+", "%20")) }
        return when {
            SCHEME.matches(text) -> text
            ' ' !in text && HOSTLIKE.matches(text) -> {
                val local = text.startsWith("localhost") || text[0].isDigit()
                (if (local) "http://" else "https://") + text
            }
            else -> searchTemplate.replace("%s", encode(text))
        }
    }

    /** `!w pineapple` is a search for "pineapple" on the site whose word is `!w`. */
    fun shortcut(input: String, all: List<Shortcut>): Pair<Shortcut, String>? {
        val word = input.trimStart().substringBefore(' ')
        val rest = input.trimStart().substringAfter(' ', "").trim()
        return if (rest.isEmpty()) null else all.find { it.word.equals(word, true) }?.let { it to rest }
    }

    private fun encode(text: String) = java.net.URLEncoder.encode(text, "UTF-8")

    /** Host without a leading `www.`, for display and matching. */
    fun host(url: String): String {
        if ("://" !in url) return ""
        return url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.")
    }
}
