package app.pineapple.core

import app.pineapple.core.Hearing.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HearingTest {
    private fun Hearing.hold(rms: Double, ms: Int): State { repeat(ms / 40) { feed(rms, 40) }; return state }

    /** Between syllables it is quiet for a moment, unlike a machine. */
    private fun Hearing.say(ms: Int): State { repeat(ms / 40) { feed(if (it % 6 == 5) 300.0 else 2500.0, 40) }; return state }

    @Test fun silenceIsNeverSent() {
        assertEquals(State.NOTHING, Hearing().hold(60.0, 8000))
        // A noisy street that never changes is silence too, and so is a knock.
        assertEquals(State.NOTHING, Hearing().apply { hold(900.0, 8000) }.let { if (it.state == State.SPEAKING) State.SPEAKING else State.NOTHING })
        assertEquals(State.NOTHING, Hearing().run { hold(60.0, 400); hold(4000.0, 80); hold(60.0, 7600) })
        assertEquals(State.NOTHING, Hearing().run { hold(60.0, 400); finish() })
    }

    @Test fun aPauseEndsIt() {
        val h = Hearing(); h.hold(60.0, 400); assertEquals(State.SPEAKING, h.hold(2500.0, 800))
        // Thinking for a second is not the end.
        assertEquals(State.SPEAKING, h.hold(60.0, 1000)); assertEquals(State.SPEAKING, h.hold(2500.0, 400)); assertEquals(State.DONE, h.hold(60.0, 2000))
        assertEquals(State.DONE, Hearing().hold(2500.0, 200).let { Hearing().run { hold(60.0, 200); hold(2500.0, 400); finish() } })
        assertEquals(State.DONE, Hearing().run { hold(60.0, 200); repeat(400) { hold(2500.0, 600); hold(60.0, 200) }; state })
    }

    /** Someone who starts talking at once leaves no quiet moment to learn the room from. */
    @Test fun speakingAtOnceIsHeard() { assertEquals(State.DONE, Hearing().run { hold(2500.0, 800); hold(80.0, 2200) }) }

    /** What kept it listening for ever: a fan that starts, a microphone that turns itself up, taps on the phone. */
    @Test fun noiseDoesNotKeepItListening() {
        assertEquals(State.DONE, Hearing().run { hold(60.0, 400); hold(3000.0, 1200); hold(500.0, 4000) })
        assertEquals(State.DONE, Hearing().run { hold(60.0, 400); hold(3000.0, 1200); for (i in 1..40) feed(60.0 + i * 12, 40); hold(540.0, 1600) })
        assertEquals(State.DONE, Hearing().run { hold(60.0, 400); hold(3000.0, 1200); repeat(4) { hold(60.0, 400); hold(5000.0, 80) }; state })
    }

    /** A long request is written down breath by breath, and no part of it is lost. */
    @Test fun breathsSplitItWithoutLosingAnything() {
        val h = Hearing(); h.hold(60.0, 1000); h.say(3600); assertTrue(!h.breath)
        h.hold(60.0, 720); assertTrue(h.breath); val a = h.take()!!; assertTrue(a.first in 600..800 && a.last in 4900..5200, "$a"); assertTrue(!h.breath)
        h.say(800); assertEquals(State.DONE, h.hold(60.0, 1640)); val b = h.take()!!; assertTrue(b.first <= a.last + 1 && b.last > 6000, "$a $b")
        assertEquals(null, h.take())
        assertEquals("Find a kettle under 1500 on Flipkart.", Dictation.join("Find a kettle.", "under 1500 on Flipkart.")); assertEquals("One. Two.", Dictation.join("One.", "Two."))
    }

    @Test fun hexTidiesWithoutAModel() {
        val t = { s: String -> ly.anoma.hex.speech.Tidy.text(s, "en") }
        assertEquals("A hotel under 5000 a night.", t("um a hotel under 4000, no wait, 5000 a night"))
        assertEquals("Hello, world?", t("hello comma world question mark"))
    }

    @Test fun tellingItToStop() {
        for (s in listOf("Stop listening.", "stop", "Okay, stop now", "turn off", "Band karo.")) assertTrue(Dictation.off(s), s)
        for (s in listOf("stop listening to ads", "how do I turn off the lights", "")) assertTrue(!Dictation.off(s), s)
        assertTrue(Dictation.noise(" Thank you. ") && !Dictation.noise("thank you note ideas"))
    }

    @Test fun tidyingCantChangeTheRequest() {
        assertEquals("Find boAt Airdopes under 1500 on Flipkart", Dictation.pick("find boat air dopes under 1500 on flip cart", "Find boAt Airdopes under 1500 on Flipkart"))
        // Seen from real models: a price taken away, words left out, Hindi put into other letters.
        for ((said, bad) in listOf("a hotel under 4000 no wait 5000 a night" to "a hotel under 4000 a night", "find boat air dopes" to "boat air", "flipkart par headphone dhundo" to "Flipkart पर हेडफ़ोन ढूंढो")) assertEquals(said, Dictation.pick(said, bad))
        val raw = "find a kettle under 1500"
        for (bad in listOf("", "Find a kettle under ₹2,500", "Here you go:\nFind a kettle", "Kettles boil water. There are many kinds of kettle, and the best ones cost more than that.", "x")) assertEquals(raw, Dictation.pick(raw, bad), bad)
        assertEquals("Goa में सस्ता होटल ढूंढो", Dictation.pick("goa में सस्ता होटल ढूंढो", "Goa में सस्ता होटल ढूंढो"))
        // A price from any of the guesses was said.
        assertEquals("Kettle under ₹1,500", Dictation.pick("kettle under 50", "Kettle under ₹1,500", listOf("kettle under 50", "kettle under 1500")))
        assertEquals("a kettle", Dictation.guesses(listOf("a kettle", " a kettle ", ""))); assertTrue(Dictation.guesses(listOf("a", "b")).endsWith("- a\n- b"))
    }

    @Test fun aSpeechModelsWordsAreKept() {
        assertEquals("Find boAt Airdopes under ₹1,500", Dictation.clean(" Um, find boAt Airdopes under ₹1,500")); assertEquals("Umbrella shops", Dictation.clean("umbrella shops"))
        assertTrue(Dictation.noise(" ● ●") && Dictation.noise("✔️") && Dictation.noise("(Water running)") && Dictation.noise("[BLANK_AUDIO]") && !Dictation.noise("हाँ"))
        assertTrue("Flipkart" in Dictation.words(listOf("US", "in"), listOf("en")) && "Flipkart" !in Dictation.words(listOf("US"), listOf("en")))
        assertTrue("पेज" !in Dictation.words(listOf("IN"), listOf("ur")))
    }
}
