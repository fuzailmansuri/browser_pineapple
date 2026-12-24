package app.pineapple.core

import kotlin.test.*

class CoreTest {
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

    @Test fun hosts() {
        assertEquals("a.com", Urls.host("https://www.A.com:443/x?y#z"))
        assertEquals("evil.com", Urls.host("https://google.com@evil.com/"))
        assertEquals("", Urls.host("about:blank"))
    }

    private fun tab(id: String, pinned: Boolean = false, used: Long = 0, space: String = "s") = TabInfo(id, space, "https://$id.com", pinned = pinned, lastUsed = used)

    @Test fun archivesOnlyOldUnpinned() {
        val now = 10 * Tabs.DAY
        val tabs = listOf(tab("old"), tab("pin", pinned = true), tab("cur"), tab("new", used = now - 1000))
        assertEquals(setOf("old"), Tabs.stale(tabs, "cur", now))
    }

    @Test fun swipeOrder() {
        val tabs = listOf(tab("a"), tab("p", pinned = true), tab("b"), tab("x", space = "other"))
        assertEquals(listOf("p", "b", "a"), Tabs.ordered(tabs, "s").map { it.id })
        assertEquals("a", Tabs.neighbour(tabs, "s", "b", 1)?.id)
        assertNull(Tabs.neighbour(tabs, "s", "a", 1))
        assertEquals("p", Tabs.neighbour(tabs, "s", null, 1)?.id)
    }

    @Test fun suggestions() {
        val now = 100 * Tabs.DAY
        val visits = listOf(Visit("https://news.com/git", "Daily", 50, now), Visit("https://github.com", "GitHub", 2, now), Visit("https://x.com", "Git tips", 1, now), Visit("https://z.com", "Z", 9, now))
        assertEquals(listOf("https://github.com", "https://news.com/git", "https://x.com"), Suggest.rank("git", visits, now).map { it.url }.let { r -> listOf(r[0]) + r.drop(1).sorted() })
        assertEquals("https://news.com/git", Suggest.rank("", visits, now).first().url)
    }

    @Test fun hdrApps() {
        assertEquals(HdrSite.YOUTUBE, HdrSite.forUrl("https://m.youtube.com/watch?v=1"))
        assertEquals(HdrSite.YOUTUBE, HdrSite.forUrl("https://youtu.be/abc"))
        assertEquals(HdrSite.NETFLIX, HdrSite.forUrl("https://www.netflix.com/in/title/80"))
        assertNull(HdrSite.forUrl("https://www.youtube.com/")); assertNull(HdrSite.forUrl("https://youtube.com.evil.net/watch"))
    }

    @Test fun findsWhatChanged() {
        val before = listOf("Price: 499 rupees today", "Posted 3 hours ago by Asha", "Same text here", "Another line").map(Changes::key).toSet()
        val now = listOf("Price: 449 rupees today", "Posted 2 days ago by Asha", "same  text here", "Another line")
        assertEquals(listOf(0), Changes.fresh(before, now))
        assertEquals(emptyList(), Changes.fresh(emptySet(), now))
        assertEquals(emptyList(), Changes.fresh(before, listOf("a", "b", "c")))
    }

    @Test fun textQueries() {
        assertEquals("\"heat\" pum*", TextSearch.query("heat: pum\""))
        assertNull(TextSearch.query("a")); assertNull(TextSearch.query("* OR"  .take(1)))
    }

    @Test fun hdrStatusNeverOverclaims() {
        val base = HdrStatus(true, decodes = true, offered = true)
        assertTrue("screen" in HdrStatus(false).headline)
        assertTrue("Choose" in base.headline)
        assertTrue("no HDR" in base.copy(offered = false).headline)
        assertTrue("isn't confirmed" in base.copy(stream = "pq", peak = 1f).headline)
        assertTrue("isn't confirmed" in base.copy(stream = "pq").headline)
        assertEquals("Playing in HDR", base.copy(stream = "pq", peak = 2f).headline)
        assertTrue("Playing in HDR" != base.copy(stream = "bt709", peak = 2f).headline)
        assertTrue("off" in base.copy(on = false, stream = "pq", peak = 2f).headline)
    }

    @Test fun adHosts() {
        assertTrue(AdHosts.blocks("securepubads.g.doubleclick.net")); assertTrue(!AdHosts.blocks("www.youtube.com")); assertTrue(!AdHosts.blocks("notcriteo.com")); assertTrue(!AdHosts.blocks(""))
    }
}
