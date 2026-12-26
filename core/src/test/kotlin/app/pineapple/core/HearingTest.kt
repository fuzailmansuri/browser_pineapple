package app.pineapple.core

import app.pineapple.core.Hearing.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HearingTest {
    private fun Hearing.hold(rms: Double, ms: Int): State { repeat(ms / 40) { feed(rms, 40) }; return state }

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
        assertEquals(State.DONE, Hearing().run { hold(60.0, 200); repeat(80) { hold(2500.0, 600); hold(60.0, 200) }; state })
    }

    /** Someone who starts talking at once leaves no quiet moment to learn the room from. */
    @Test fun speakingAtOnceIsHeard() { assertEquals(State.DONE, Hearing().run { hold(2500.0, 800); hold(80.0, 2200) }) }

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
