package app.pineapple.core

object ResourceType {
    const val DOCUMENT = 1
    const val SUBDOCUMENT = 2
    const val SCRIPT = 4
    const val STYLESHEET = 8
    const val IMAGE = 16
    const val FONT = 32
    const val MEDIA = 64
    const val XHR = 128
    const val PING = 256
    const val WEBSOCKET = 512
    const val OTHER = 1024
    const val POPUP = 2048

    /** ABP semantics: a filter with no type option covers everything except documents and popups. */
    const val DEFAULT = SUBDOCUMENT or SCRIPT or STYLESHEET or IMAGE or FONT or MEDIA or XHR or PING or WEBSOCKET or OTHER

    fun named(name: String): Int = when (name) {
        "script" -> SCRIPT
        "image" -> IMAGE
        "stylesheet", "css" -> STYLESHEET
        "xmlhttprequest", "xhr" -> XHR
        "subdocument", "frame" -> SUBDOCUMENT
        "document", "doc" -> DOCUMENT
        "font" -> FONT
        "media" -> MEDIA
        "ping", "beacon" -> PING
        "websocket" -> WEBSOCKET
        "other", "object" -> OTHER
        "popup" -> POPUP
        else -> 0
    }
}

class Request(val url: String, val host: String, val pageHost: String, val type: Int, val thirdParty: Boolean) {
    val lower: String = url.lowercase()
}

private class NetworkFilter(
    val pattern: String,
    val hostAnchor: Boolean,
    val startAnchor: Boolean,
    val endAnchor: Boolean,
    val types: Int,
    /** null = any, true = only third-party, false = only first-party. */
    val thirdParty: Boolean?,
    val includeDomains: List<String>,
    val excludeDomains: List<String>,
    val important: Boolean,
) {
    fun matches(r: Request): Boolean {
        if (types and r.type == 0) return false
        if (thirdParty != null && thirdParty != r.thirdParty) return false
        if (excludeDomains.any { hostWithin(r.pageHost, it) }) return false
        if (includeDomains.isNotEmpty() && includeDomains.none { hostWithin(r.pageHost, it) }) return false
        return matchesUrl(r)
    }

    private fun matchesUrl(r: Request): Boolean {
        val url = r.lower
        if (startAnchor) return matchAt(url, 0, 0)
        if (hostAnchor) {
            val hostStart = url.indexOf("://").let { if (it < 0) return false else it + 3 }
            val hostEnd = hostStart + r.host.length
            var at = hostStart
            while (at in hostStart until hostEnd) {
                if (matchAt(url, at, 0)) return true
                at = url.indexOf('.', at) + 1
                if (at == 0) break
            }
            return false
        }
        val lead = pattern.firstOrNull() ?: return true
        if (lead == '*' || lead == '^') return url.indices.any { matchAt(url, it, 0) }
        var at = url.indexOf(lead)
        while (at >= 0) {
            if (matchAt(url, at, 0)) return true
            at = url.indexOf(lead, at + 1)
        }
        return false
    }

    /** Linear glob with a single backtrack point: `*` is any run, `^` a separator or the end of the URL. */
    private fun matchAt(url: String, urlStart: Int, patternStart: Int): Boolean {
        var u = urlStart
        var p = patternStart
        var starP = -1
        var starU = 0
        while (true) {
            if (p == pattern.length) {
                if (!endAnchor || u == url.length) return true
            } else {
                val c = pattern[p]
                if (c == '*') { starP = p++; starU = u; continue }
                if (u < url.length && (c == url[u] || (c == '^' && isSeparator(url[u])))) { p++; u++; continue }
                if (u == url.length && c == '^') { p++; continue }
            }
            if (starP < 0 || starU >= url.length) return false
            u = ++starU
            p = starP + 1
        }
    }
}

private fun isSeparator(c: Char) = !(c.isLetterOrDigit() || c == '_' || c == '-' || c == '.' || c == '%')

private fun hostWithin(host: String, domain: String): Boolean {
    if (domain.endsWith(".*")) {
        val stem = domain.dropLast(1)
        return host.startsWith(stem) || host.contains(".$stem")
    }
    return host == domain || (host.length > domain.length && host.endsWith(domain) && host[host.length - domain.length - 1] == '.')
}

/** Filters bucketed by a token that must appear in any URL they match, so a lookup touches few of them. */
private class FilterIndex {
    private val byHost = HashMap<String, MutableList<NetworkFilter>>()
    private val byToken = HashMap<String, MutableList<NetworkFilter>>()
    private val untokenised = ArrayList<NetworkFilter>()

    fun add(f: NetworkFilter) {
        val bareHost = f.pattern.removeSuffix("^")
        if (f.hostAnchor && f.pattern.endsWith("^") && '.' in bareHost && bareHost.all { it.isLetterOrDigit() || it == '.' || it == '-' }) {
            byHost.getOrPut(bareHost) { ArrayList(1) }.add(f)
            return
        }
        val token = bestToken(f)
        if (token == null) untokenised.add(f) else byToken.getOrPut(token) { ArrayList(1) }.add(f)
    }

    fun find(r: Request, tokens: List<String>): NetworkFilter? {
        var host = r.host
        while (true) {
            byHost[host]?.firstOrNull { it.matches(r) }?.let { return it }
            val dot = host.indexOf('.')
            if (dot < 0) break
            host = host.substring(dot + 1)
        }
        for (t in tokens) byToken[t]?.firstOrNull { it.matches(r) }?.let { return it }
        return untokenised.firstOrNull { it.matches(r) }
    }

    /** Only tokens bounded on both sides inside the pattern are guaranteed to be whole tokens in the URL. */
    private fun bestToken(f: NetworkFilter): String? {
        var best: String? = null
        val p = f.pattern
        var i = 0
        while (i < p.length) {
            if (!isTokenChar(p[i])) { i++; continue }
            val start = i
            while (i < p.length && isTokenChar(p[i])) i++
            val leftBound = if (start == 0) f.hostAnchor || f.startAnchor else p[start - 1] != '*'
            val rightBound = if (i == p.length) f.endAnchor else p[i] != '*'
            val t = p.substring(start, i)
            if (leftBound && rightBound && t.length > 1 && t !in COMMON && t.length > (best?.length ?: 0)) best = t
        }
        return best
    }

    companion object {
        private val COMMON = setOf("http", "https", "www", "com", "js", "net", "org")
        fun isTokenChar(c: Char) = c in 'a'..'z' || c in '0'..'9'
        fun tokens(url: String): List<String> {
            val out = LinkedHashSet<String>()
            var i = 0
            while (i < url.length) {
                if (!isTokenChar(url[i])) { i++; continue }
                val start = i
                while (i < url.length && isTokenChar(url[i])) i++
                if (i - start > 1) out.add(url.substring(start, i))
            }
            return out.toList()
        }
    }
}

/**
 * Matches the network and cosmetic parts of EasyList syntax.
 *
 * Filters that use options this engine cannot honour (redirects, CSP injection, scriptlets, regexes)
 * are skipped, never approximated: a misread filter breaks pages.
 */
class FilterEngine(private val suffixes: PublicSuffix) {
    private val important = FilterIndex()
    private val block = FilterIndex()
    private val allow = FilterIndex()

    private val classSelectors = HashMap<String, MutableList<String>>()
    private val idSelectors = HashMap<String, MutableList<String>>()
    private val genericSelectors = ArrayList<String>()
    private val siteSelectors = HashMap<String, MutableList<String>>()
    private val siteExceptions = HashMap<String, MutableSet<String>>()
    private val globalExceptions = HashSet<String>()

    var networkCount = 0; private set
    var cosmeticCount = 0; private set
    var skippedCount = 0; private set

    fun load(lines: Sequence<String>) = lines.forEach(::addLine)

    fun isThirdParty(host: String, pageHost: String) =
        pageHost.isNotEmpty() && suffixes.registrable(host) != suffixes.registrable(pageHost)

    fun shouldBlock(url: String, pageHost: String, type: Int): Boolean {
        val host = hostOf(url) ?: return false
        val r = Request(url, host, pageHost.lowercase(), type, isThirdParty(host, pageHost.lowercase()))
        val tokens = FilterIndex.tokens(r.lower)
        if (important.find(r, tokens) != null) return true
        return block.find(r, tokens) != null && allow.find(r, tokens) == null
    }

    /** Selectors that always apply on [host], before anything is known about its DOM. */
    fun selectorsFor(host: String): List<String> {
        val hidden = exceptionsFor(host)
        val out = ArrayList<String>()
        forEachParent(host) { siteSelectors[it]?.let(out::addAll) }
        out.addAll(genericSelectors)
        return out.filter { it !in hidden }.distinct()
    }

    /** Generic selectors relevant to class names and ids actually present in the page. */
    fun selectorsForTokens(host: String, classes: Collection<String>, ids: Collection<String>): List<String> {
        val hidden = exceptionsFor(host)
        val out = LinkedHashSet<String>()
        classes.forEach { classSelectors[it]?.let(out::addAll) }
        ids.forEach { idSelectors[it]?.let(out::addAll) }
        return out.filter { it !in hidden }
    }

    private fun exceptionsFor(host: String): Set<String> {
        val out = HashSet(globalExceptions)
        forEachParent(host) { siteExceptions[it]?.let(out::addAll) }
        return out
    }

    private inline fun forEachParent(host: String, action: (String) -> Unit) {
        var h = host.lowercase()
        while (true) {
            action(h)
            val dot = h.indexOf('.')
            if (dot < 0) return
            h = h.substring(dot + 1)
        }
    }

    private fun addLine(raw: String) {
        val line = raw.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return
        val hash = line.indexOf('#')
        if (hash >= 0) {
            val marker = COSMETIC_MARKERS.firstOrNull { line.startsWith(it, hash) }
            if (marker != null) return addCosmetic(line.substring(0, hash), marker, line.substring(hash + marker.length))
            if (line.startsWith("#")) return
        }
        HOSTS_LINE.matchEntire(line)?.let {
            val host = it.groupValues[1]
            return if (host == "localhost" || host == "0.0.0.0") Unit else addNetwork("||$host^")
        }
        addNetwork(line)
    }

    private fun addCosmetic(domains: String, marker: String, selector: String) {
        val procedural = PROCEDURAL.any { it in selector } || selector.startsWith("+js(") || selector.startsWith("^")
        // Braces would let a filter list escape the selector and inject arbitrary CSS.
        if (marker !in setOf("##", "#@#") || procedural || '{' in selector || '}' in selector) { skippedCount++; return }
        val (excluded, included) = domains.lowercase().split(',').map { it.trim() }.filter { it.isNotEmpty() }.partition { it[0] == '~' }
        cosmeticCount++
        if (marker == "#@#") {
            if (included.isEmpty()) globalExceptions.add(selector)
            included.forEach { siteExceptions.getOrPut(it) { HashSet() }.add(selector) }
            return
        }
        excluded.forEach { siteExceptions.getOrPut(it.drop(1)) { HashSet() }.add(selector) }
        if (included.isNotEmpty()) {
            included.forEach { siteSelectors.getOrPut(it) { ArrayList(1) }.add(selector) }
            return
        }
        val name = LEADING_NAME.find(selector)
        when {
            name == null -> genericSelectors.add(selector)
            selector[0] == '.' -> classSelectors.getOrPut(name.groupValues[1]) { ArrayList(1) }.add(selector)
            else -> idSelectors.getOrPut(name.groupValues[1]) { ArrayList(1) }.add(selector)
        }
    }

    private fun addNetwork(line: String) {
        val exception = line.startsWith("@@")
        var body = if (exception) line.substring(2) else line
        var types = 0
        var notTypes = 0
        var third: Boolean? = null
        var isImportant = false
        val include = ArrayList<String>()
        val exclude = ArrayList<String>()

        val dollar = body.lastIndexOf('$')
        if (dollar >= 0 && dollar < body.length - 1 && body[dollar + 1] != '/') {
            for (opt in body.substring(dollar + 1).lowercase().split(',')) {
                val negated = opt.startsWith("~")
                val name = opt.removePrefix("~")
                val type = ResourceType.named(name)
                when {
                    type != 0 -> if (negated) notTypes = notTypes or type else types = types or type
                    name == "third-party" || name == "3p" -> third = !negated
                    name == "first-party" || name == "1p" -> third = negated
                    name == "important" -> isImportant = true
                    name == "all" -> types = types or ResourceType.DEFAULT or ResourceType.DOCUMENT or ResourceType.POPUP
                    name == "match-case" || name == "_" -> Unit
                    name.startsWith("domain=") || name.startsWith("from=") -> name.substringAfter('=').split('|').forEach {
                        if (it.startsWith("~")) exclude.add(it.drop(1)) else if (it.isNotEmpty()) include.add(it)
                    }
                    else -> { skippedCount++; return }
                }
            }
            body = body.substring(0, dollar)
        }
        if (body.length > 1 && body.startsWith("/") && body.endsWith("/")) { skippedCount++; return }

        val hostAnchor = body.startsWith("||")
        val startAnchor = !hostAnchor && body.startsWith("|")
        body = body.removePrefix(if (hostAnchor) "||" else if (startAnchor) "|" else "")
        val endAnchor = body.endsWith("|")
        if (endAnchor) body = body.dropLast(1)
        body = body.lowercase().trim('*').let { if (it.isEmpty() && include.isEmpty()) { skippedCount++; return } else it }

        val mask = (if (types != 0) types else ResourceType.DEFAULT) and notTypes.inv()
        val filter = NetworkFilter(body, hostAnchor, startAnchor, endAnchor, mask, third, include, exclude, isImportant)
        (if (exception) allow else if (isImportant) important else block).add(filter)
        networkCount++
    }

    companion object {
        private val COSMETIC_MARKERS = listOf("#@#", "#?#", "#$#", "#%#", "#@?#", "#@$#", "##")
        private val PROCEDURAL = listOf(":has-text(", ":-abp-", ":xpath(", ":matches-", ":upward(", ":remove(", ":style(", ":min-text-length(", ":others(", ":watch-attr(")
        private val HOSTS_LINE = Regex("""(?:0\.0\.0\.0|127\.0\.0\.1)\s+([A-Za-z0-9.-]+)(?:\s*#.*)?""")
        private val LEADING_NAME = Regex("""^[.#]([A-Za-z_-][\w-]*)""")

        fun hostOf(url: String): String? {
            val start = url.indexOf("://").let { if (it < 0) return null else it + 3 }
            var end = start
            while (end < url.length && url[end] != '/' && url[end] != '?' && url[end] != '#') end++
            val authority = url.substring(start, end).substringAfterLast('@')
            val host = if (authority.startsWith("[")) authority.substringBefore(']').drop(1) else authority.substringBefore(':')
            return host.lowercase().ifEmpty { null }
        }
    }
}
