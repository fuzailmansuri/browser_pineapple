package app.pineapple.core

/** Works out what is new on a page since the last visit, from its passages of text. */
object Changes {
    private val AGO = Regex("""\b(\d+|an?|a few)\s*(s|secs?|seconds?|m|mins?|minutes?|h|hrs?|hours?|d|days?|weeks?|months?|years?)\s+ago\b|\bjust now\b""", RegexOption.IGNORE_CASE)
    private val SPACE = Regex("\\s+")

    /** Ages like "3 hours ago" move on every visit without anything having changed. */
    fun key(passage: String): Int = passage.replace(AGO, "").replace(SPACE, " ").trim().lowercase().hashCode()

    /** Positions of passages that were not there before. Empty for pages that are mostly different, where marking everything helps nobody. */
    fun fresh(before: Set<Int>, now: List<String>): List<Int> {
        if (before.isEmpty() || now.isEmpty()) return emptyList()
        val new = now.indices.filter { key(now[it]) !in before }
        return if (new.size > now.size * 0.6) emptyList() else new
    }
}

object TextSearch {
    /** User text to a full-text query: every word must appear, the last one may be unfinished. */
    fun query(input: String): String? {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(input).map { it.value }.toList()
        if (words.sumOf { it.length } < 3) return null
        return words.mapIndexed { i, w -> if (i == words.lastIndex) "$w*" else "\"$w\"" }.joinToString(" ")
    }
}
