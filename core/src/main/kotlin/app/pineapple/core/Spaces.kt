package app.pineapple.core

data class Space(val id: String, val name: String, val color: Int, val ownLogins: Boolean = false)

data class TabInfo(
    val id: String,
    val space: String,
    val url: String,
    val title: String = "",
    val pinned: Boolean = false,
    val private: Boolean = false,
    val lastUsed: Long = 0,
)

data class Favorite(val url: String, val title: String)

data class Visit(val url: String, val title: String, val count: Int, val last: Long)

object Tabs {
    const val DAY = 24 * 60 * 60 * 1000L

    /** Arc's rule: unpinned tabs untouched for [after] ms leave the sidebar. Private tabs never persist anyway. */
    fun stale(tabs: List<TabInfo>, current: String?, now: Long, after: Long = DAY): Set<String> =
        tabs.filter { !it.pinned && it.id != current && now - it.lastUsed > after }.mapTo(HashSet()) { it.id }

    /** Tabs that look finished: copies of a page that is open in a newer tab, and tabs left alone for [idle] ms. Never pinned ones or [current]. */
    fun clutter(tabs: List<TabInfo>, space: String, current: String?, now: Long, idle: Long = DAY / 8): Set<String> {
        val here = tabs.filter { it.space == space }
        val keep = here.groupBy { it.url.substringBefore('#').removeSuffix("/") }.values.mapTo(HashSet()) { same ->
            (same.find { it.id == current } ?: same.find { it.pinned } ?: same.maxBy { it.lastUsed }).id
        }
        return here.filter { !it.pinned && it.id != current && (it.id !in keep || now - it.lastUsed > idle) }.mapTo(HashSet()) { it.id }
    }

    /** Sidebar order: pinned first, then today's tabs, newest at the top. */
    fun ordered(tabs: List<TabInfo>, space: String): List<TabInfo> =
        tabs.filter { it.space == space }.let { all -> all.filter { it.pinned } + all.filter { !it.pinned }.asReversed() }

    /** The tab a swipe lands on, or null at the ends. */
    fun neighbour(tabs: List<TabInfo>, space: String, current: String?, step: Int): TabInfo? {
        val list = ordered(tabs, space)
        val at = list.indexOfFirst { it.id == current }
        return if (at < 0) list.firstOrNull() else list.getOrNull(at + step)
    }
}

object Suggest {
    /** Best matches for typed text: host prefix beats word prefix beats substring, then frequency and recency. */
    fun rank(query: String, visits: List<Visit>, now: Long, limit: Int = 6): List<Visit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return visits.sortedByDescending { score(it, now) }.take(limit)
        return visits.mapNotNull { v ->
            val host = Urls.host(v.url)
            val title = v.title.lowercase()
            val match = when {
                host.startsWith(q) -> 8.0
                title.split(' ', '-', '|').any { it.startsWith(q) } -> 4.0
                q in title || q in v.url.lowercase() -> 2.0
                else -> return@mapNotNull null
            }
            v to match * (1 + score(v, now))
        }.sortedByDescending { it.second }.map { it.first }.take(limit)
    }

    private fun score(v: Visit, now: Long) = kotlin.math.ln(1.0 + v.count) / (1.0 + (now - v.last).coerceAtLeast(0) / (7.0 * Tabs.DAY))
}

/** Sites whose HDR video needs its own way in. */
enum class HdrSite {
    YOUTUBE,
    ;

    companion object {
        fun forUrl(url: String): HdrSite? {
            val host = Urls.host(url)
            val path = url.substringAfter("://").substringAfter('/', "")
            return when {
                host == "youtu.be" && path.isNotEmpty() -> YOUTUBE
                (host == "youtube.com" || host == "m.youtube.com") && (path.startsWith("watch") || path.startsWith("shorts/")) -> YOUTUBE
                else -> null
            }
        }
    }
}
