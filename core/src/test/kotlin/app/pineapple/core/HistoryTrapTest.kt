package app.pineapple.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// What is left when Blood stops in the middle of a call. Each class needs a process of its own, because the first failure
// is final, and a Blood library built to fail on the letter Ω.

private const val NOW = 1_800_000_000_000
private fun page(title: String) = Visit("https://a.b/", title, 1, NOW)
private fun open() = assertNotNull(History.open()).apply { put(1, page("page")) }

private fun assertBroken(h: History, other: History) {
    assertNull(h.rank("page", NOW))
    h.put(2, page("page")); h.remove(1)
    assertNull(h.rank("page", NOW), "still broken")
    h.close()
    assertNull(History.open(), "a broken index keeps its memory, so there must not be another")
    other.use { assertEquals(listOf(1L), it.rank("page", NOW)?.toList(), "an index from before still works") }
}

class HistoryTrapInPutTest { @Test fun broken() { val other = open(); assertBroken(open().apply { put(3, page("Ω")) }, other) } }

class HistoryTrapInRankTest { @Test fun broken() { val other = open(); assertBroken(open().apply { assertNull(rank("Ω", NOW)) }, other) } }

/** Closed before anything could notice, as when the owner clears the history right after. */
class HistoryTrapThenCloseTest { @Test fun noNewIndex() { open().apply { put(3, page("Ω")) }.close(); assertNull(History.open()) } }

/** Blood has room for 65,535 indexes; one more is a trap in `create`. */
class HistoryTrapInCreateTest { @Test fun broken() {
    val all = generateSequence { History.open() }.take(70_000).toList()
    assertTrue(all.size in 65_000..65_535, "${all.size}")
    all.forEach { it.close() }
    assertNull(History.open())
} }
