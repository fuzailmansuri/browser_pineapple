package ly.anoma.hex.speech

// Hex's own file also reads its settings; here only what the text rules need is left.

enum class Style { Polished, Casual, Notes, Verbatim }

/** What was dictated in: Whisper's two-letter name for it. */
class DictationLanguage(val code: String)

internal data class SpeechOptions(val style: Style, val spoken: DictationLanguage, val clean: Boolean, val translate: Boolean,
                                  val lowercase: Boolean = false, val endWithPeriod: Boolean = true,
                                  val formatLists: Boolean = false, val spokenPunctuation: Boolean = false,
                                  val vocabulary: List<String> = emptyList(), val fixes: List<DictationFix> = emptyList(),
                                  val replacements: List<WordReplacement> = emptyList())

/** The door to Hex's rules for the rest of the app: from what was heard to what was meant, without another model. */
object Tidy {
    fun text(heard: String, language: String, style: Style = Style.Polished, clean: Boolean = true, lowercase: Boolean = false, period: Boolean = true, lists: Boolean = false, punctuation: Boolean = true, vocabulary: List<String> = emptyList(), replacements: List<Pair<String, String>> = emptyList()): String =
        SpokenText.format(heard, SpeechOptions(style, DictationLanguage(language), clean, false, lowercase, period, lists, punctuation, vocabulary, emptyList(), replacements.map { (a, b) -> WordReplacements.cleaned(a, b) }))
}
