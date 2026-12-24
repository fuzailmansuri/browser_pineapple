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

    @Test fun youTubeIds() {
        assertEquals("LXb3EKWsInQ", YouTube.videoId("https://m.youtube.com/watch?pp=x&v=LXb3EKWsInQ&t=3#a"))
        assertEquals("LXb3EKWsInQ", YouTube.videoId("https://www.youtube.com/shorts/LXb3EKWsInQ?x=1"))
        assertEquals("LXb3EKWsInQ", YouTube.videoId("https://youtu.be/LXb3EKWsInQ"))
        assertEquals("LXb3EKWsInQ", YouTube.videoId("https://www.youtube.com/embed/LXb3EKWsInQ?rel=0"))
        assertNull(YouTube.videoId("https://www.youtube.com/feed/subscriptions")); assertNull(YouTube.videoId("https://www.youtube.com/subscriptions"))
        assertNull(YouTube.videoId("https://youtube.com.evil.net/watch?v=LXb3EKWsInQ")); assertNull(YouTube.videoId("https://www.youtube.com/watch?v=x"))
    }

    @Test fun manifestKeepsHdrOnly() {
        val sdr = YtFormat(315, "https://a/?x=1&y=2", "video/webm", "vp9", 9, "0-1", "2-3", 3840, 2160, 60)
        val hdr = sdr.copy(itag = 337, codecs = "vp9.2", transfer = 16)
        val sound = YtFormat(251, "https://a/s", "audio/webm", "opus", 1, "0-1", "2-3", sampleRate = 48000)
        val m = YouTube.manifest(listOf(sdr, hdr, sound), 61_005)
        assertTrue("id=\"337\"" in m && "id=\"251\"" in m && "id=\"315\"" !in m && "x=1&amp;y=2" in m && "PT61.005S" in m && "vp09.02.51.10.01.09.16.09.00" in m)
        assertTrue("id=\"315\"" in YouTube.manifest(listOf(sdr, sound), 1000))
    }

    @Test fun cookiesStayWithTheirHost() {
        val s = Stream("https://video.example/a.m3u8?t=|1", Stream.Kind.HLS, headers = mapOf("Cookie" to "id=1", "Authorization" to "x", "Referer" to "https://example/"))
        assertEquals("id=1", s.headersFor("video.example")["Cookie"])
        assertEquals(setOf("Referer"), s.headersFor("cdn.other").keys)
        assertEquals(setOf("Referer"), s.headersFor(null).keys)
    }

    @Test fun tenBit() {
        assertTrue(isTenBit("hvc1.2.4.L153.B0,mp4a.40.2") && isTenBit("av01.0.13M.10.0.110.09.16.09.0") && isTenBit("vp09.02.51.10") && isTenBit("dvh1.05.06"))
        assertTrue(!isTenBit("hvc1.1.6.L93.B0") && !isTenBit("avc1.64002A") && !isTenBit("av01.0.13M.08") && !isTenBit(null) && !isTenBit("vp9"))
    }

    @Test fun vaultRoundTripAndTampering() {
        fun lock(d: ByteArray, p: String) = java.io.ByteArrayOutputStream().also { o -> Vault.lock(o, p.toCharArray()).use { it.write(d) } }.toByteArray()
        fun unlock(b: ByteArray, p: String) = Vault.unlock(b.inputStream(), p.toCharArray()).readBytes()
        val data = kotlin.random.Random(1).nextBytes(2_500_000)
        val locked = lock(data, "correct horse")
        assertTrue(data.contentEquals(unlock(locked, "correct horse")))
        assertEquals(0, unlock(lock(ByteArray(0), "x"), "x").size)
        kotlin.test.assertFailsWith<Vault.WrongPassword> { unlock(locked, "wrong") }
        kotlin.test.assertFailsWith<java.io.IOException> { unlock(locked.copyOf().also { it[2_000_000] = (it[2_000_000] + 1).toByte() }, "correct horse") }
        // Cut off exactly after the first block.
        kotlin.test.assertFailsWith<java.io.IOException> { unlock(locked.copyOf(24 + 5 + (1 shl 20) + 16), "correct horse") }
        kotlin.test.assertFailsWith<java.io.IOException> { unlock("hello".toByteArray(), "x") }
    }

    @Test fun clutterIsCopiesAndForgottenTabs() {
        val h = 60 * 60 * 1000L; val now = 100 * h
        fun t(id: String, url: String, ago: Long, pinned: Boolean = false, space: String = "a") = TabInfo(id, space, url, "", pinned = pinned, lastUsed = now - ago * h)
        val tabs = listOf(t("old", "https://a.x/", 1), t("new", "https://a.x/#top", 0), t("idle", "https://b.x", 4), t("pin", "https://c.x", 50, true), t("copyOfPin", "https://c.x", 0), t("now", "https://d.x", 9), t("other", "https://e.x", 9, space = "b"), t("fresh", "https://f.x", 1))
        assertEquals(setOf("old", "idle", "copyOfPin"), Tabs.clutter(tabs, "a", "now", now))
    }
}
