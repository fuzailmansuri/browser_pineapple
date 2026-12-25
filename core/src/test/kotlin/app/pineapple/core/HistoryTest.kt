package app.pineapple.core

import kotlin.random.Random
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class HistoryTest {
    private val now = 1_800_000_000_000
    private val words = listOf("Pineapple", "news", "HDR", "video", "Über", "मुंबई", "recipe", "Kotlin", "rust-lang", "map|city", "İstanbul", "mail", "🍍 fruit")
    private val hosts = listOf("https://www.example.com", "https://m.youtube.com", "https://news.site.org:8080", "https://user@git.host.dev", "http://Mail.Google.com", "about:blank", "https://a.b?x=/y", "https://rust-lang.org#top")

    private fun pages(n: Int): List<Visit> { val r = Random(7); return List(n) { Visit("${hosts.random(r)}/${words.random(r)}/$it", List(4) { words.random(r) }.joinToString(" "), r.nextInt(1, 400), now - it * 60_000L) } }
    private fun index(all: List<Visit>) = assertNotNull(History.open(), "The native library was not built").apply { all.forEachIndexed { i, v -> put(i.toLong(), v) } }

    @Test fun sameOrderAsKotlin() {
        val all = pages(3000)
        index(all).use { h ->
            for (q in listOf("pi", "youtube", "m.you", "news", "über", "मुं", "RUST", "city", "git.host", "example.com/hdr", "a.b", "🍍", "/299", " hdr ", "nothing here", ""))
                assertEquals(if (q.isEmpty()) emptyList() else Suggest.rank(q, all, now), assertNotNull(h.rank(q, now)).map { all[it.toInt()] }, q)
        }
    }

    @Test fun changesAndRemovals() = index(pages(5)).use { h ->
        h.put(3, Visit("https://changed.dev", "New title", 1, now))
        assertContentEquals(longArrayOf(3), h.rank("changed", now))
        h.remove(0); h.remove(3); h.remove(3)
        assertContentEquals(longArrayOf(), h.rank("changed", now))
        assertEquals(setOf(1L, 2L, 4L), h.rank("/", now, 10)?.toSet())
        h.close(); assertContentEquals(longArrayOf(), h.rank("/", now))
    }

    @Test fun speed() {
        val all = pages(100_000)
        lateinit var h: History
        val build = measureNanoTime { h = index(all) }
        fun ms(run: (String) -> Unit): Double { val q = listOf("y", "pin", "news", "youtube", "zzz"); repeat(6) { q.forEach(run) }; return measureNanoTime { repeat(6) { q.forEach(run) } } / 30e6 }
        println("100,000 pages, one key: native %.2f ms, Kotlin %.2f ms. Building %.0f ms".format(ms { h.rank(it, now) }, ms { Suggest.rank(it, all, now) }, build / 1e6))
        h.close()
    }
}
