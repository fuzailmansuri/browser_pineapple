package app.pineapple.core

import java.io.File
import kotlin.system.measureNanoTime
import kotlin.test.*

class CoreTest {
    private val psl = PublicSuffix(sequenceOf("com", "uk", "co.uk", "net", "*.ck", "!www.ck", "github.io"))
    private fun engine(vararg f: String) = FilterEngine(psl).apply { load(f.asSequence()) }
    private val S = ResourceType.SCRIPT

    @Test fun suffixes() {
        assertEquals("example.co.uk", psl.registrable("a.b.example.co.uk"))
        assertEquals("example.com", psl.registrable("example.com"))
        assertEquals("a.b.ck", psl.registrable("x.a.b.ck"))
        assertEquals("www.ck", psl.registrable("www.ck"))
        assertEquals("me.github.io", psl.registrable("me.github.io"))
        assertEquals("10.0.0.1", psl.registrable("10.0.0.1"))
    }

    @Test fun hostAnchors() {
        val e = engine("||ads.com^")
        assertTrue(e.shouldBlock("https://x.ads.com/a.js", "news.com", S))
        assertTrue(e.shouldBlock("https://ads.com", "news.com", S))
        assertFalse(e.shouldBlock("https://notads.com/a.js", "news.com", S))
        assertFalse(e.shouldBlock("https://news.com/?u=ads.com/", "news.com", S))
        assertFalse(e.shouldBlock("https://ads.com.evil.net/", "news.com", S))
        assertFalse(e.shouldBlock("https://ads.com/", "", ResourceType.DOCUMENT))
    }

    @Test fun optionsAndExceptions() {
        val e = engine("||t.com^\$third-party,script", "@@||t.com/ok.js\$domain=news.com", "/banner/*/ad_\$image,domain=~safe.com", "||x.com^\$csp=foo")
        assertTrue(e.shouldBlock("https://t.com/a.js", "news.com", S))
        assertFalse(e.shouldBlock("https://t.com/a.js", "www.t.com", S))
        assertFalse(e.shouldBlock("https://t.com/a.png", "news.com", ResourceType.IMAGE))
        assertFalse(e.shouldBlock("https://t.com/ok.js", "m.news.com", S))
        assertTrue(e.shouldBlock("https://t.com/ok.js", "other.com", S))
        assertTrue(e.shouldBlock("https://cdn.com/banner/1/ad_2.png", "a.com", ResourceType.IMAGE))
        assertFalse(e.shouldBlock("https://cdn.com/banner/1/ad_2.png", "safe.com", ResourceType.IMAGE))
        assertEquals(1, e.skippedCount)
    }

    @Test fun importantBeatsException() {
        val e = engine("||t.com^\$important", "@@||t.com^")
        assertTrue(e.shouldBlock("https://t.com/a.js", "a.com", S))
    }

    @Test fun anchorsAndWildcards() {
        val e = engine("|https://cdn.com/ad*.js|", "&adslot=")
        assertTrue(e.shouldBlock("https://cdn.com/ad-1.js.js", "a.com", S))
        assertFalse(e.shouldBlock("https://cdn.com/ad-1.js?x", "a.com", S))
        assertTrue(e.shouldBlock("https://a.com/p?q=1&adslot=3", "a.com", S))
    }

    @Test fun cosmetics() {
        val e = engine("##.ad-box", "##.ad-box > a", "###top-ad", "news.com##.promo", "ok.com#@#.ad-box", "~x.com##.y", "a.com##+js(foo)", "##.z{color:red}", "##[data-ad]")
        assertEquals(listOf(".promo", "[data-ad]"), e.selectorsFor("www.news.com"))
        assertEquals(listOf(".ad-box", ".ad-box > a", "#top-ad"), e.selectorsForTokens("a.com", listOf("ad-box", "q"), listOf("top-ad")))
        assertEquals(listOf(".ad-box > a"), e.selectorsForTokens("ok.com", listOf("ad-box"), listOf()))
        assertEquals(listOf(), e.selectorsForTokens("x.com", listOf("y"), listOf()))
        assertEquals(2, e.skippedCount)
    }

    @Test fun urls() {
        val s = "https://duckduckgo.com/?q=%s"
        assertEquals("https://a.com/?id=1#x", Urls.clean("https://a.com/?utm_source=q&id=1&fbclid=z#x"))
        assertEquals("https://a.com/", Urls.clean("https://a.com/?gclid=1"))
        assertEquals("https://a.com/?b=%20&c", Urls.clean("https://a.com/?b=%20&c"))
        assertEquals("https://news.com/x", Urls.fromInput(" news.com/x ", s))
        assertEquals("http://localhost:8080", Urls.fromInput("localhost:8080", s))
        assertEquals("http://192.168.1.1/a", Urls.fromInput("192.168.1.1/a", s))
        assertEquals("https://duckduckgo.com/?q=what+is+hdr", Urls.fromInput("what is hdr", s))
        assertEquals("https://duckduckgo.com/?q=javascript%3Aalert%281%29", Urls.fromInput("javascript:alert(1)", s))
    }

    @Test fun hdrLeavesMidtonesAlone() {
        val b = HdrBoost(3f)
        assertEquals(1f, b.gain(0.2f)); assertEquals(3f, b.gain(1f), 1e-4f)
        assertTrue((0..99).all { b.gain(it / 100f) <= b.gain((it + 1) / 100f) })
        val white = b.map(IntArray(30) { -1 }, 6, 5)
        assertTrue(white.all { it == 255.toByte() })
        assertTrue(b.map(IntArray(30) { 0xff777777.toInt() }, 6, 5).all { it == 0.toByte() })
    }

    @Test fun realLists() {
        val dir = System.getProperty("fixtures").ifEmpty { return }
        val e = FilterEngine(File(dir, "public_suffix_list.dat").useLines { PublicSuffix(it) })
        val load = measureNanoTime { listOf("easylist.txt", "easyprivacy.txt").forEach { f -> File(dir, f).useLines { e.load(it) } } }
        println("loaded net=${e.networkCount} cosmetic=${e.cosmeticCount} skipped=${e.skippedCount} in ${load / 1_000_000}ms")
        val blocked = listOf("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "https://securepubads.g.doubleclick.net/tag/js/gpt.js",
            "https://www.google-analytics.com/analytics.js", "https://cdn.taboola.com/libtrc/x/loader.js", "https://static.criteo.net/js/ld/ld.js")
        val allowed = listOf("https://cdn.jsdelivr.net/npm/react/index.js", "https://en.wikipedia.org/w/load.php?modules=startup", "https://ajax.googleapis.com/ajax/libs/jquery/3.7.1/jquery.min.js", "https://github.githubassets.com/assets/app.js")
        blocked.forEach { assertTrue(e.shouldBlock(it, "news.example.com", S), it) }
        allowed.forEach { assertFalse(e.shouldBlock(it, "news.example.com", S), it) }
        val urls = blocked + allowed
        repeat(3000) { i -> e.shouldBlock(urls[i % urls.size], "news.example.com", S) }
        val n = 20000
        val t = measureNanoTime { repeat(n) { i -> e.shouldBlock(urls[i % urls.size] + "?$i", "news.example.com", S) } }
        println("match avg ${t / n / 1000.0} us")
    }
}
