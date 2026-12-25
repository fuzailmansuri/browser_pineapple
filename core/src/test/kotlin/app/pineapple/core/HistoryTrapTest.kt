package app.pineapple.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What is left when Blood stops in the middle of a call. Runs only against a Blood library built to fail on the letter Ω. */
class HistoryTrapTest {
    private val now = 1_800_000_000_000
    private fun page(title: String) = Visit("https://a.b/", title, 1, now)
    private fun open() = assertNotNull(History.open()).apply { put(1, page("page")) }
    private fun assertBroken(h: History) {
        assertNull(h.rank("page", now))
        h.put(2, page("page")); h.remove(1)
        assertNull(h.rank("page", now), "still broken")
        h.close()
        open().use { assertEquals(listOf(1L), it.rank("page", now)?.toList(), "a new index works") }
    }

    @Test fun inPut() = assertBroken(open().apply { put(3, page("Ω")) })

    @Test fun inRank() = assertBroken(open().apply { assertNull(rank("Ω", now)) })

    /** Blood has room for 65,535 indexes, less those broken above; one more is a trap in `create`. */
    @Test fun inCreate() {
        val all = generateSequence { History.open() }.take(70_000).toList()
        try { assertTrue(all.size in 65_000..65_535, "${all.size}"); assertNull(History.open()) } finally { all.forEach { it.close() } }
        open().close()
    }
}
