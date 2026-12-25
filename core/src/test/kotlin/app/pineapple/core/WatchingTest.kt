package app.pineapple.core

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class WatchingTest {
    @Test fun readsCaptionFiles() {
        val srt = parseCaptions("\uFEFF1\r\n00:00:01,000 --> 00:00:03,500\r\n<i>Hello</i> &amp; welcome\r\nsecond line\r\n\r\n2\r\n01:00:00,5 --> 01:00:02,000\r\nनमस्ते\r\n")
        assertEquals(listOf(1000L, 3_600_500L), srt.map { it.from })
        assertEquals("Hello & welcome\nsecond line", srt.at(3499))
        assertEquals("", srt.at(3500))
        val vtt = parseCaptions("WEBVTT\n\nNOTE hi\n\n00:02.000 --> 00:04.000 align:start line:0\n<v Ann>One\n\n00:03.000 --> 00:05.000\nTwo")
        assertEquals("One\nTwo", vtt.at(3200))
        val ass = parseCaptions("[Script Info]\n[V4+ Styles]\nFormat: Name, Fontname\n[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\nDialogue: 0,0:00:01.50,0:00:02.00,Default,,0,0,0,,{\\b1}Yes, really\\Nno\nDialogue: 0,bad,0:00:02.00,Default,,0,0,0,,x")
        assertEquals("Yes, really\nno", ass.at(1500))
        assertEquals(1, ass.size)
        // Not captions, backwards, empty or cut short.
        assertTrue(parseCaptions("<html>1 --> 2</html>").isEmpty())
        assertTrue(parseCaptions("").isEmpty())
        assertTrue(parseCaptions("00:00:05,000 --> 00:00:01,000\nx").isEmpty())
        assertTrue(parseCaptions("00:00:01,000 --> 00:00:02,000").isEmpty())
    }

    @Test fun readsOldEncodings() {
        assertEquals("café", captionText("café".toByteArray(charset("windows-1252"))))
        assertEquals("café", captionText("café".toByteArray()))
        assertEquals("é", captionText("\uFEFFé".toByteArray(Charsets.UTF_16LE)).removePrefix("\uFEFF"))
    }

    @Test fun placesWorthKeeping() {
        assertTrue(worthKeeping(60_000, 600_000))
        assertFalse(worthKeeping(60_000, 200_000))
        assertFalse(worthKeeping(5_000, 600_000))
        assertFalse(worthKeeping(570_000, 600_000))
        assertFalse(worthKeeping(60_000, 0))
    }

    @Test fun videoFileNames() {
        assertTrue(isVideoName("https://a.com/b/Film.MKV?key=1#t=3"))
        assertTrue(isVideoName("clip.m2ts"))
        assertFalse(isVideoName("https://a.com/file.zip?name=x.mp4"))
        assertFalse(isVideoName("https://a.mp4/"))
        assertFalse(isVideoName("mkv"))
    }

    @Test fun labelsTellTheTruth() {
        assertEquals("HDR10", pictureLabel("HDR10", false, true, false))
        assertEquals("HDR10 video, SDR screen", pictureLabel("HDR10", false, false, false))
        assertEquals("HDR10 video, shown without HDR", pictureLabel("HDR10", true, true, false))
        assertEquals("SDR", pictureLabel(null, false, true, false))
        assertEquals("SDR, brightened", pictureLabel(null, false, true, true))
        assertEquals("Dolby Digital Plus", formatName("audio/eac3"))
        assertEquals("5.1", speakers(6))
    }
}
