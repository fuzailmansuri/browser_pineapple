package app.pineapple.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Odd input, with the answers the Rust version gave when these were written. Every native version must give the same. */
class HistoryEdgeTest {
    private val now = 1_800_000_000_000
    private fun open(vararg titles: String) = assertNotNull(History.open(), "The native library was not built").apply { titles.forEachIndexed { i, t -> put(i.toLong(), Visit("https://a.b/", t, 1, now)) } }
    private fun History.found(q: String, limit: Int = 6) = assertNotNull(rank(q, now, limit)).toList()

    @Test fun zeroCharacter() = open("a\u0000b", "ab").use { h ->
        assertEquals(listOf(0L), h.found("A\u0000B"))
        assertEquals(listOf(0L), h.found("\u0000"))
        assertEquals(listOf(1L), h.found("ab"))
    }

    @Test fun emoji() = open("one 🍍", "🍌").use { h ->
        assertEquals(listOf(0L), h.found("🍍"))
        assertEquals(listOf(1L), h.found(" 🍌 "))
        assertEquals(emptyList(), h.found("\uD83C"), "half of both")
    }

    /** Half an emoji turns the whole emoji next to it into replacement characters too. */
    @Test fun loneSurrogateBesideEmoji() = open("x \uD83C🍍 é", "🍍").use { h ->
        assertEquals(listOf(1L), h.found("🍍"))
        assertEquals(listOf(0L), h.found("\uFFFD".repeat(9)))
        assertEquals(emptyList(), h.found("\uFFFD".repeat(10)))
        assertEquals(listOf(0L), h.found("\uD83C🍍 É"))
    }

    @Test fun nullStrings() = open("kept").use { h ->
        fun native(name: String) = History::class.java.declaredMethods.first { it.name == name && java.lang.reflect.Modifier.isNative(it.modifiers) }.apply { isAccessible = true }
        val index = History::class.java.getDeclaredField("index").apply { isAccessible = true }.getLong(h)
        native("put").invoke(null, index, 0L, null, "new", 1, now)
        native("put").invoke(null, index, 7L, "https://new.org/", null, 1, now)
        assertEquals(listOf(0L), h.found("kept"))
        assertEquals(emptyList(), h.found("new"))
        assertContentEquals(longArrayOf(), native("rank").invoke(null, index, null, now, 6) as LongArray)
    }

    @Test fun useAfterCloseAndClosingTwice() {
        val h = open("page")
        h.close(); h.close()
        h.put(5, Visit("https://a.b/", "page", 1, now)); h.remove(0)
        assertEquals(emptyList(), h.found("page"))
        open("page").use { assertEquals(listOf(0L), it.found("page")) }
        h.close()
    }

    @Test fun limits() = open("a", "a", "a").use { h ->
        assertEquals(emptyList(), h.found("a", 0))
        assertEquals(emptyList(), h.found("a", -1))
        assertEquals(listOf(0L), h.found("a", 1))
        assertEquals(listOf(0L, 1L, 2L), h.found("a", 4))
        assertEquals(listOf(0L, 1L, 2L), h.found("a", Int.MAX_VALUE))
    }

    @Test fun tiesGoToTheNewestThenTheLowestRow() = assertNotNull(History.open()).use { h ->
        h.put(9, Visit("https://a.b/", "tie", 0, now)); h.put(4, Visit("https://a.b/", "tie", 0, now)); h.put(6, Visit("https://a.b/", "tie", 0, now + 1))
        assertEquals(listOf(6L, 4L, 9L), h.found("tie"))
    }

    @Test fun lowerCase() = open("ΟΔΟΣ ΣΑΣ", "İstanbul", "ẞ", "\u00a0ǅ\u3000").use { h ->
        assertEquals(listOf(0L), h.found("οδος σας"))
        assertEquals(emptyList(), h.found("οδοσ"))
        assertEquals(listOf(1L), h.found("i\u0307stan"))
        assertEquals(listOf(2L), h.found("ß"))
        assertEquals(listOf(3L), h.found("\u3000ǆ\u2003"), "white space beyond ASCII is trimmed")
    }

    /** The same letters with the title starting elsewhere are a different page. */
    @Test fun lineBreakMovedBetweenAddressAndTitle() = assertNotNull(History.open()).use { h ->
        h.put(1, Visit("x\nword", "end", 1, now)); h.put(2, Visit("y", "a word", 1, now - 1))
        assertEquals(listOf(2L, 1L), h.found("word"))
        h.put(1, Visit("x", "word\nend", 1, now))
        assertEquals(listOf(1L, 2L), h.found("word"))
    }

    /** A week halves what visits are worth: ln 4 / 2 = ln 2, so three visits a week ago equal one now. */
    @Test fun aWeekToTheMillisecond() = assertNotNull(History.open()).use { h ->
        val week = 604_800_000L
        h.put(1, Visit("https://a.b/", "n", 1, now)); h.put(2, Visit("https://a.b/", "n", 3, now - week + 1)); h.put(3, Visit("https://a.b/", "n", 3, now - week - 1))
        assertEquals(listOf(2L, 1L, 3L), h.found("n"))
    }

    @Test fun hugeNumbers() = assertNotNull(History.open()).use { h ->
        h.put(1, Visit("https://a.b/", "n", Int.MAX_VALUE, Long.MIN_VALUE)); h.put(2, Visit("https://a.b/", "n", 0, Long.MAX_VALUE)); h.put(3, Visit("https://a.b/", "n", -1, now))
        assertEquals(listOf(1L, 2L, 3L), h.found("n"))
    }
}
