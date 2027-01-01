package app.pineapple.core

import app.pineapple.core.AppLinks.Do
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLinksTest {
    private fun decide(web: Boolean, tapped: Boolean = false, after: Boolean = false, private: Boolean = false, on: Boolean = true, same: Boolean = false, again: Boolean = false) =
        AppLinks.decide(web, tapped, after, private, on, same, again)

    @Test fun webLinksAreOfferedAndOnlyFollowingATapOpens() {
        assertEquals(Do.OFFER, decide(web = true, tapped = true))
        assertEquals(Do.OPEN, decide(web = true, after = true))
        assertEquals(Do.LOAD, decide(web = true))
        assertEquals(Do.LOAD, decide(web = true, tapped = true, same = true))
        assertEquals(Do.LOAD, decide(web = true, after = true, same = true))
        assertEquals(Do.LOAD, decide(web = true, after = true, on = false))
        assertEquals(Do.LOAD, decide(web = true, after = true, again = true))
    }

    @Test fun appAddressesNeedATap() {
        assertEquals(Do.DROP, decide(web = false))
        assertEquals(Do.ASK, decide(web = false, tapped = true))
        assertEquals(Do.OPEN, decide(web = false, after = true))
        assertEquals(Do.ASK, decide(web = false, after = true, on = false))
        assertEquals(Do.DROP, decide(web = false, after = true, again = true))
    }

    @Test fun privateTabsNeverLeaveWithoutAsking() {
        for (web in listOf(true, false)) for (tapped in listOf(true, false)) for (after in listOf(true, false))
            assertFalse(decide(web, tapped, after, private = true) == Do.OPEN)
    }

    @Test fun aTapCountsForALittleWhile() {
        val t = Trail("shop.com", 1000)
        assertTrue(t.follows(true, 9000))
        assertFalse(t.follows(true, 12_000))
        assertTrue(t.follows(false, 2500))
        assertFalse(t.follows(false, 5000))
    }

    @Test fun sites() {
        assertTrue(AppLinks.sameSite("m.youtube.com", "youtube.com"))
        assertFalse(AppLinks.sameSite("bank.com", "shop.com"))
        assertFalse(AppLinks.sameSite("", ""))
    }

    @Test fun pickerListsWhatThePageAsksFor() {
        val of = { e: String -> mapOf("pdf" to "application/pdf", "jpg" to "image/jpeg")[e] }
        assertEquals(listOf("application/pdf"), Uploads.pickerTypes(listOf(".PDF"), of))
        assertEquals(listOf("image/*", "image/jpeg"), Uploads.pickerTypes(listOf("image/*", ".jpg"), of))
        assertEquals(listOf("*/*"), Uploads.pickerTypes(listOf(".pdf", ".xyz"), of))
        assertEquals(listOf("*/*"), Uploads.pickerTypes(emptyList(), of))
        assertTrue(Uploads.camera(listOf("image/*")))
        assertFalse(Uploads.camera(listOf("image/*", "application/pdf")))
    }
}
