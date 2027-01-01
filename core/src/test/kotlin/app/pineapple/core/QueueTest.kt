package app.pineapple.core

import app.pineapple.core.Queue.Move
import app.pineapple.core.Queue.Stage
import app.pineapple.core.Resume.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QueueTest {
    @Test fun moves() {
        assertEquals(Stage.RUNNING, Queue.next(Stage.WAITING, Move.BEGIN))
        assertEquals(Stage.PAUSED, Queue.next(Stage.RUNNING, Move.PAUSE))
        assertEquals(Stage.WAITING, Queue.next(Stage.PAUSED, Move.RESUME))
        assertEquals(Stage.WAITING, Queue.next(Stage.FAILED, Move.RESUME))
        assertEquals(Stage.DONE, Queue.next(Stage.RUNNING, Move.FINISH))
        // A worker that ends late must not undo a pause, and a finished file stays finished.
        assertNull(Queue.next(Stage.PAUSED, Move.FINISH))
        assertNull(Queue.next(Stage.PAUSED, Move.FAIL))
        assertNull(Queue.next(Stage.DONE, Move.RESUME))
    }

    @Test fun closingTheAppPausesWhatWasLive() {
        assertEquals(listOf(Stage.PAUSED, Stage.PAUSED, Stage.PAUSED, Stage.FAILED, Stage.DONE), Stage.entries.map { Queue.next(it, Move.APP_CLOSED) })
    }

    @Test fun threeAtOnceOldestFirst() {
        data class T(val id: Int, val stage: Stage, val busy: Boolean)
        val all = listOf(T(1, Stage.RUNNING, true), T(2, Stage.PAUSED, true), T(3, Stage.WAITING, false), T(4, Stage.WAITING, false))
        assertEquals(listOf(3), Queue.toStart(all, { it.stage }, { it.busy }).map { it.id })
        assertEquals(emptyList(), Queue.toStart(all, { it.stage }, { it.busy }, limit = 1))
    }
}

class ResumeTest {
    private fun judge(asked: Long, status: Int, range: String? = null, etag: String? = "\"a\"", total: Long = 100, type: String? = "application/zip") =
        Resume.judge(asked, status, range, etag, "\"a\"", total, type, "application/zip")

    @Test fun rangeIsAskedOnlyWithACheck() {
        assertEquals(mapOf("Accept-Encoding" to "identity", "Range" to "bytes=40-", "If-Range" to "\"a\""), Resume.headers(40, "\"a\"", "Mon"))
        assertEquals("Mon", Resume.headers(40, "W/\"a\"", "Mon")["If-Range"])
        assertNull(Resume.headers(40, "W/\"a\"", null)["Range"])
        assertNull(Resume.headers(0, "\"a\"", null)["Range"])
    }

    @Test fun whenContinuingIsOffered() {
        assertTrue(Resume.possible("https://a/b", "\"a\"", null, "bytes", null))
        assertFalse(Resume.possible("https://a/b", "\"a\"", null, "none", null))
        assertFalse(Resume.possible("https://a/b", "\"a\"", null, null, "gzip"))
        assertFalse(Resume.possible("https://a/b", null, null, "bytes", null))
        assertFalse(Resume.possible("blob:https://a/b", "\"a\"", null, null, null))
    }

    @Test fun answers() {
        assertEquals(Verdict.APPEND, judge(40, 206, "bytes 40-99/100"))
        assertEquals(Verdict.APPEND, judge(0, 200))
        assertEquals(Verdict.WHOLE, judge(40, 200))
        assertEquals(Verdict.CHANGED, judge(40, 206, "bytes 0-99/100"))
        assertEquals(Verdict.CHANGED, judge(40, 206, "bytes 40-199/200"))
        assertEquals(Verdict.CHANGED, judge(40, 206, "bytes 40-99/100", etag = "\"b\""))
        assertEquals(Verdict.CHANGED, judge(40, 206, null))
        assertEquals(Verdict.COMPLETE, judge(100, 416, "bytes */100"))
        assertEquals(Verdict.CHANGED, judge(100, 416, "bytes */50"))
        assertEquals(Verdict.LOGIN, judge(40, 401))
        assertEquals(Verdict.LOGIN, judge(40, 200, type = "text/html; charset=utf-8"))
        assertEquals(Verdict.EXPIRED, judge(0, 410))
        assertEquals(Verdict.REFUSED, judge(0, 500))
    }

    @Test fun filesOverFourGigabytes() {
        assertEquals(Verdict.APPEND, judge(5_000_000_000, 206, "bytes 5000000000-5999999999/6000000000", total = 6_000_000_000))
        assertEquals("bytes=5000000000-", Resume.headers(5_000_000_000, "\"a\"", null)["Range"])
    }

    @Test fun plainWords() {
        assertEquals(Resume.NO_SPACE, Resume.failure("write failed: ENOSPC", true, 10, 0))
        assertEquals(Resume.NO_SPACE, Resume.failure(null, true, 10, 20))
        assertEquals("No internet connection", Resume.failure("timeout", false, 10, 0))
        assertEquals("The connection dropped", Resume.failure("reset", true, 100, 20))
    }
}

class ScreenTest {
    @Test fun onlyWideVideosTurnTheScreen() {
        assertTrue(turnsToLandscape(1920, 1080))
        assertFalse(turnsToLandscape(1080, 1920))
        assertFalse(turnsToLandscape(720, 720))
        assertFalse(turnsToLandscape(0, 0))
    }

    @Test fun hdrNeedsTheDataAndTheScreen() {
        assertTrue(showsHdr(gainmap = true, pqOrHlg = false, screenHdr = true))
        assertTrue(showsHdr(gainmap = false, pqOrHlg = true, screenHdr = true))
        assertFalse(showsHdr(gainmap = false, pqOrHlg = false, screenHdr = true))
        assertFalse(showsHdr(gainmap = true, pqOrHlg = true, screenHdr = false))
    }

    @Test fun savedVideoNames() {
        assertEquals("Trip.mkv", videoName("Trip", "https://a.example/v/file.mkv?token=1", ""))
        assertEquals("Trip.mp4", videoName("Trip.mp4", "https://a.example/v.mp4", ""))
        assertEquals("clip.mp4", videoName("", "https://a.example/clip.mp4", ""))
        assertEquals("Trip.webm", videoName("Trip", "https://a.example/get.php", "", byteArrayOf(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()) + "webm".toByteArray()))
        assertEquals("Trip", videoName("Trip", "https://a.example/get.php", ""))
        assertEquals("Trip.m4a", videoName("Trip", "https://a.example/x", "audio/mp4"))
        assertEquals("Episode 1.2.mp4", videoName("Episode 1.2", "https://a.example/x", "video/mp4"))
        assertEquals("video/quicktime", mediaType("a.mov"))
    }

    @Test fun namesFitTheStorage() {
        assertEquals("a b.zip", fileName("a/b.zip"))
        val long = fileName("ä".repeat(200) + ".zip")
        assertTrue(long.endsWith(".zip") && long.toByteArray().size <= 180)
        assertEquals("Download", fileName(" .. "))
    }
}
