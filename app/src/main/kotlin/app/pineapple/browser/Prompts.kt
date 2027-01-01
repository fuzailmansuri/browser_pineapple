package app.pineapple.browser

import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

/** A question for the user. Every path must call exactly one of the callbacks, or the page hangs. */
sealed interface Ask {
    val cancel: () -> Unit

    class Message(val title: String, val text: String, val ok: String, val no: String?, val confirm: () -> Unit, val reject: () -> Unit, override val cancel: () -> Unit) : Ask
    class Input(val title: String, val text: String, val value: String, val confirm: (String) -> Unit, override val cancel: () -> Unit) : Ask
    class Login(val text: String, val user: String, val passwordOnly: Boolean, val confirm: (String, String) -> Unit, override val cancel: () -> Unit) : Ask
    class Choices(val text: String, val items: List<Choice>, val multiple: Boolean, val confirm: (List<String>) -> Unit, override val cancel: () -> Unit) : Ask
    class DateTime(val type: Int, val value: String, val confirm: (String) -> Unit, override val cancel: () -> Unit) : Ask
}

class Choice(val id: String, val label: String, val selected: Boolean, val enabled: Boolean, val header: Boolean)

/** What only the activity can do. */
interface Host {
    fun pickFiles(mimeTypes: Array<String>, multiple: Boolean, capture: Boolean, done: (List<android.net.Uri>) -> Unit)
    /** Goes back to the app that was in front before. */
    fun leave() {}
    fun requestPermissions(permissions: Array<String>, done: (Boolean) -> Unit)
    fun share(text: String)
    /** Light turned to dark, or back. */
    fun recolor()
    /** Asks the phone's owner to prove it is them. */
    fun unlock(done: (Boolean) -> Unit)
    fun fileContext(): android.content.Context
}

class PagePrompts(private val ask: (Ask) -> Unit, private val host: () -> Host?) : PromptDelegate {
    private fun result(show: ((PromptResponse) -> Unit) -> Unit): GeckoResult<PromptResponse> = GeckoResult<PromptResponse>().also { r ->
        var done = false
        show { if (!done) { done = true; r.complete(it) } }
    }

    override fun onAlertPrompt(s: GeckoSession, p: PromptDelegate.AlertPrompt) = result { done ->
        ask(Ask.Message(p.title.orEmpty(), p.message.orEmpty(), "OK", null, { done(p.dismiss()) }, {}, { done(p.dismiss()) }))
    }

    override fun onButtonPrompt(s: GeckoSession, p: PromptDelegate.ButtonPrompt) = result { done ->
        val no = { done(p.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)) }
        ask(Ask.Message(p.title.orEmpty(), p.message.orEmpty(), "OK", "Cancel", { done(p.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)) }, no, no))
    }

    override fun onTextPrompt(s: GeckoSession, p: PromptDelegate.TextPrompt) = result { done ->
        ask(Ask.Input(p.title.orEmpty(), p.message.orEmpty(), p.defaultValue.orEmpty(), { done(p.confirm(it)) }, { done(p.dismiss()) }))
    }

    override fun onColorPrompt(s: GeckoSession, p: PromptDelegate.ColorPrompt) = result { done ->
        ask(Ask.Input("Choose a color", "Enter a hex color such as #ff8800", p.defaultValue.orEmpty(), { v -> done(if (Regex("#[0-9a-fA-F]{6}").matches(v)) p.confirm(v) else p.dismiss()) }, { done(p.dismiss()) }))
    }

    override fun onAuthPrompt(s: GeckoSession, p: PromptDelegate.AuthPrompt) = result { done ->
        val only = p.authOptions.flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
        ask(Ask.Login(p.message ?: p.authOptions.uri.orEmpty(), p.authOptions.username.orEmpty(), only, { u, pw -> done(if (only) p.confirm(pw) else p.confirm(u, pw)) }, { done(p.dismiss()) }))
    }

    override fun onChoicePrompt(s: GeckoSession, p: PromptDelegate.ChoicePrompt) = result { done ->
        val multiple = p.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE
        val items = p.choices.flatMap { c ->
            val group = c.items
            if (group == null) listOf(c.toUi()) else listOf(Choice(c.id, c.label, false, false, true)) + group.map { it.toUi() }
        }
        ask(Ask.Choices(p.message.orEmpty(), items, multiple, { ids -> done(if (multiple) p.confirm(ids.toTypedArray()) else p.confirm(ids.first())) }, { done(p.dismiss()) }))
    }

    private fun PromptDelegate.ChoicePrompt.Choice.toUi() = Choice(id, label, selected, !disabled && !separator, false)

    override fun onDateTimePrompt(s: GeckoSession, p: PromptDelegate.DateTimePrompt) = result { done ->
        ask(Ask.DateTime(p.type, p.defaultValue.orEmpty(), { done(p.confirm(it)) }, { done(p.dismiss()) }))
    }

    override fun onFilePrompt(s: GeckoSession, p: PromptDelegate.FilePrompt) = result { done ->
        val h = host()
        if (h == null) done(p.dismiss()) else h.pickFiles(p.mimeTypes?.map { it.toString() }.orEmpty().toTypedArray(), p.type == PromptDelegate.FilePrompt.Type.MULTIPLE, p.capture != PromptDelegate.FilePrompt.Capture.NONE) { uris ->
            done(when {
                uris.isEmpty() -> p.dismiss()
                p.type == PromptDelegate.FilePrompt.Type.MULTIPLE -> p.confirm(h.fileContext(), uris.toTypedArray())
                else -> p.confirm(h.fileContext(), uris.first())
            })
        }
    }

    override fun onPopupPrompt(s: GeckoSession, p: PromptDelegate.PopupPrompt) = result { done ->
        val no = { done(p.confirm(AllowOrDeny.DENY)) }
        ask(Ask.Message("Open a pop-up?", p.targetUri.orEmpty(), "Open", "Block", { done(p.confirm(AllowOrDeny.ALLOW)) }, no, no))
    }

    override fun onBeforeUnloadPrompt(s: GeckoSession, p: PromptDelegate.BeforeUnloadPrompt) = result { done ->
        val stay = { done(p.confirm(AllowOrDeny.DENY)) }
        ask(Ask.Message("Leave this page?", "Changes you made may not be saved.", "Leave", "Stay", { done(p.confirm(AllowOrDeny.ALLOW)) }, stay, stay))
    }

    override fun onRepostConfirmPrompt(s: GeckoSession, p: PromptDelegate.RepostConfirmPrompt) = result { done ->
        val no = { done(p.confirm(AllowOrDeny.DENY)) }
        ask(Ask.Message("Send the form again?", "Reloading repeats what you submitted, such as a payment.", "Send again", "Cancel", { done(p.confirm(AllowOrDeny.ALLOW)) }, no, no))
    }

    override fun onSharePrompt(s: GeckoSession, p: PromptDelegate.SharePrompt) = result { done ->
        host()?.share(listOfNotNull(p.text, p.uri).joinToString("\n"))
        done(p.confirm(PromptDelegate.SharePrompt.Result.SUCCESS))
    }
}
