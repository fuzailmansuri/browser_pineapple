package app.pineapple.core

/** Registrable-domain lookup backed by the Mozilla public suffix list. */
class PublicSuffix(lines: Sequence<String>) {
    private val rules = HashSet<String>()

    init {
        for (raw in lines) {
            val line = raw.trim()
            if (line.isNotEmpty() && !line.startsWith("//")) rules.add(line)
        }
    }

    /** `a.b.example.co.uk` -> `example.co.uk`. IPs and bare suffixes are returned unchanged. */
    fun registrable(host: String): String {
        if (host.isEmpty() || host.contains(':') || host.last().isDigit()) return host
        val labels = host.split('.')
        var suffixLabels = 1
        for (i in labels.indices) {
            val candidate = labels.subList(i, labels.size).joinToString(".")
            if ("!$candidate" in rules) { suffixLabels = labels.size - i - 1; break }
            val wildcard = i + 1 < labels.size && "*." + labels.subList(i + 1, labels.size).joinToString(".") in rules
            if (candidate in rules || wildcard) { suffixLabels = labels.size - i; break }
        }
        val take = suffixLabels + 1
        return if (labels.size <= take) host else labels.takeLast(take).joinToString(".")
    }
}
