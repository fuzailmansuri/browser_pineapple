package app.pineapple.core

/**
 * Tells speech from the room's noise, and notices when someone has finished. Fed the loudness of 40 ms of sound after another.
 *
 * The room is the quietest tenth of the last two seconds, so a fan, a street or a microphone that turns itself up is learned within moments.
 * Voice has to be louder than that, and come near how loud the speaker has been. A knock or a tap is too short to be a word (Hex's rule), so it never makes anyone wait.
 */
class Hearing(private val pause: Int = PAUSE, private val most: Int = MOST, private val patience: Int = PATIENCE) {
    enum class State { WAITING, SPEAKING, DONE, NOTHING }
    var state = State.WAITING; private set
    /** 0 to 1, for showing that something is heard. The scale is Hex's. */
    var level = 0f; private set
    private val last = ArrayDeque<Double>()
    private var talk = 0.0
    private var run = 0; private var gap = 0; private var quiet = 0; private var total = 0
    private var from = -1; private var to = 0

    fun feed(rms: Double, ms: Int): State {
        if (state == State.DONE || state == State.NOTHING) return state
        total += ms
        level = (kotlin.math.sqrt(rms / 32768) * 3.2).coerceIn(0.0, 1.0).toFloat()
        last.addLast(rms); if (last.size > 50) last.removeFirst()
        // Someone who starts talking at once has not shown us the room yet.
        val floor = last.sorted().take(maxOf(1, last.size / 10)).average().coerceIn(20.0, if (last.size < 8) 400.0 else 6000.0)
        val voice = rms > maxOf(floor * 2.5, 150.0, talk * 0.3)
        if (voice) { if (run == 0) start = total - ms; run += ms; gap = 0 } else { gap += ms; if (gap > GAP) run = 0 }
        quiet += ms
        if (run >= WORD) {
            state = State.SPEAKING; quiet = gap; talk = maxOf(rms, talk * 0.985)
            if (from < 0) from = start
            to = total - gap
        }
        if (state == State.SPEAKING && quiet >= pause || total >= most) state = if (state == State.SPEAKING) State.DONE else State.NOTHING
        else if (state == State.WAITING && total >= patience) state = State.NOTHING
        return state
    }
    private var start = 0

    /** The user tapped to finish. Everything up to now counts: the last word may be a quiet one. */
    fun finish(): State { state = if (state == State.SPEAKING || state == State.DONE) State.DONE.also { if (from >= 0) to = total } else State.NOTHING; return state }

    /** Someone took a breath after saying enough to be written down already. */
    val breath get() = state == State.SPEAKING && quiet >= BREATH && from >= 0 && to - from >= ENOUGH
    /** Where the speech since the last call lies, in milliseconds from the start, with Hex's 0.3 s before and 0.5 s after it, where words begin and end softly. */
    fun take(): IntRange? { if (from < 0) return null; val r = maxOf(0, from - 300) until minOf(total, to + 500); from = -1; run = 0; return r }

    companion object { const val PAUSE = 1600; const val PATIENCE = 7000; const val MOST = 300_000; const val BREATH = 720; const val ENOUGH = 3000; const val GAP = 120; const val WORD = 160 }
}

/** Turning what was heard into what was meant. */
object Dictation {
    val SYSTEM = """
        You correct what a phone's speech recognizer wrote down. The user is giving a request to a web browser.
        Fix only words it misheard: names of sites, brands, products and places that sound like what was written, and punctuation.
        Keep every other word, every number, and the language and script. If you are not sure, keep what was written.
        Never answer the request, translate, add or leave anything out. Return only the corrected request.
    """.trimIndent()

    /** For a model that is given the sound itself. */
    const val LISTEN = "Write down exactly what is said in this recording, in the language and script it is spoken in. Leave out sounds like um and uh. Never translate, answer or add anything. Return only the words."

    /** Names a speech model should expect. Without them it writes "boat air dopes", and Hindi in Urdu letters. */
    fun names(countries: Collection<String>): List<String> = listOf("Amazon", "Wikipedia", "Gmail", "WhatsApp", "Instagram", "Reddit", "iPhone", "PDF") +
        if (countries.any { it.equals("IN", true) }) listOf("Flipkart", "Myntra", "Swiggy", "Zomato", "IRCTC", "Paytm", "boAt Airdopes", "OnePlus", "Jio", "UPI", "Goa") else emptyList()

    /** The same as a line of speech, which is how Whisper takes a hint. It also shows it which letters to write in. */
    fun words(countries: Collection<String>, languages: Collection<String>): String {
        val all = "Pilot, open YouTube. " + names(countries).joinToString() + "."
        if (countries.none { it.equals("IN", true) }) return all
        val india = all.dropLast(1) + ", ₹1,500."
        return if ("ur" in languages) india else "$india इस पेज को समझाओ।"
    }

    /** What a speech model heard, without the "um" at the start. Its words are better than a second model's idea of them. */
    fun clean(heard: String): String {
        val t = heard.trim().removeSurrounding("\"").replace(Regex("^((um+|uh+|hmm+|erm*)[,.… ]+)+", RegexOption.IGNORE_CASE), "").trim()
        return t.replaceFirstChar { it.uppercase() }
    }

    /** Hands-free is told to stop. Only as the whole request, so "stop listening to ads" isn't one. */
    fun off(said: String) = Regex("(please |ok |okay |pilot |hey pilot )*(stop|stop listening|turn off|switch off|turn it off|go to sleep|that's all|bas|band karo|band kar do|chup)( now| please| pilot)*", RegexOption.IGNORE_CASE).matches(said.trim().trimEnd('.', '!', '।').replace(",", ""))
    /** What recognizers write down when they are given noise. */
    fun noise(said: String) = said.none { it.isLetterOrDigit() } || Regex("[(\\[*].*[)\\]*]").matches(said.trim()) || said.trim().trimEnd('.', '!').lowercase() in setOf("", "you", "thank you", "thanks", "thanks for watching", "thank you for watching", "bye", "hmm", "um", "uh", "okay", "ok", "so")

    /** Puts a piece of speech after the ones before it. A model ends every piece with a full stop, which is wrong if the sentence went on. */
    fun join(before: String, next: String): String {
        val b = before.trim(); val n = next.trim()
        return if (b.isEmpty()) n else if (n.isEmpty()) b else if (n.first().isLowerCase()) b.removeSuffix("...").removeSuffix("…").removeSuffix(".") + " " + n else "$b $n"
    }

    /** Several guesses at the same words say more than the best one: where they differ is where the recognizer was unsure. */
    fun guesses(all: List<String>): String = all.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(5).let { g ->
        if (g.size < 2) g.firstOrNull().orEmpty() else "The recognizer was unsure. Its guesses at the same words, likeliest first. Return one request:\n" + g.joinToString("\n") { "- $it" }
    }

    /** The model's version, unless it did something other than tidying. */
    fun pick(heard: String, tidied: String, others: List<String> = emptyList()): String {
        val raw = heard.trim()
        val t = tidied.replace(Regex("(?s)<think>.*?</think>"), "").trim().removeSurrounding("\"").removeSurrounding("“", "”").trim()
        if (t.isEmpty() || '\n' in t && '\n' !in raw) return raw
        if (t.length > raw.length * 1.5 + 12 || t.length < raw.length * 0.6) return raw
        if (raw.all { it.code < 0x250 } && t.any { it.isLetter() && it.code >= 0x250 }) return raw
        // A price or a count that wasn't said, or is gone, would change the request.
        if (digits(t).size < digits(raw).size) return raw
        val said = (others + raw).flatMap { digits(it) }.toSet()
        if (said.isNotEmpty() && digits(t).any { d -> said.none { d == it || d.trimEnd('0') == it.trimEnd('0') } }) return raw
        return t
    }
    private fun digits(s: String) = Regex("\\d+").findAll(s.replace(Regex("(?<=\\d)[,. ](?=\\d)"), "")).map { it.value }.toSet()
}
