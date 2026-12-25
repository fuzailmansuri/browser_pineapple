package app.pineapple.pilot

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import app.pineapple.browser.Browser
import app.pineapple.browser.Tab
import app.pineapple.core.Item
import app.pineapple.core.Move
import app.pineapple.core.PilotRules
import app.pineapple.core.Sight
import app.pineapple.core.Urls
import app.pineapple.core.Verdict
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.coroutines.resume

/** Something only the user can settle. */
class Question(val text: String, val kind: Kind) {
    enum class Kind { ALLOW, ANSWER, YOURS }
    internal val reply = CompletableDeferred<String?>()
    /** Null is a no. */
    fun answer(said: String?) { reply.complete(said) }
}

/** One goal being flown. */
class Flight(val goal: String, val aloud: Boolean) {
    /** What has been done so far, in the model's words. */
    val steps = mutableStateListOf<String>()
    var question by mutableStateOf<Question?>(null)
    var result by mutableStateOf<String?>(null)
    var failed by mutableStateOf(false)
    val over get() = result != null
    internal val past = ArrayList<String>()
}

/** Works the page towards a goal: look, ask the model for one step, check it against [PilotRules], take it, repeat. */
class Pilot(private val context: Context, private val scope: CoroutineScope, private val browser: Browser) {
    private val safe = Safe(context)
    val chatGpt = ChatGpt(safe)
    var maker by mutableStateOf(Maker.entries.find { it.name == safe.text("maker") })
        private set
    var model by mutableStateOf(maker?.let { safe.text("model_${it.name}") })
        private set
    var models by mutableStateOf<List<String>>(emptyList())
        private set
    /** Why the last sign-in or key didn't work. */
    var trouble by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
        private set
    var flight by mutableStateOf<Flight?>(null)
        private set
    /** Words to start from when something elsewhere asks for Pilot. Null while nobody does. */
    var wanted by mutableStateOf<String?>(null)
    val recent = mutableStateListOf<String>().apply { runCatching { JSONArray(safe.text("recent") ?: "[]").let { a -> repeat(a.length()) { add(a.getString(it)) } } } }
    val ready get() = maker != null && model != null

    /** Whose key page was just opened, so coming back lands on the right field. */
    var getting by mutableStateOf<Maker?>(null)
    private var practice: Practice? = null
    private var stage: Tab? = null

    private var job: Job? = null
    private var brain: Brain? = null
    private var turn = 0
    private var voice: TextToSpeech? = null

    // Choosing who thinks

    fun address() = safe.text("own") ?: Maker.OWN.base
    private fun build(m: Maker, id: String) = Brain(m, if (m == Maker.OWN) address() else m.base, id) { if (m == Maker.CHATGPT) chatGpt.bearer() else safe.secret(m.name) }

    /** Opens the maker's own sign-in page in a tab, and comes back when it is done. */
    fun signIn() = connect(Maker.CHATGPT) {
        val attempt = withContext(Dispatchers.IO) { chatGpt.Attempt() }
        attempt.use {
            browser.open(attempt.address)
            val tab = browser.current
            val yes = suspendCancellableCoroutine { c ->
                c.invokeOnCancellation { attempt.close() }
                scope.launch(Dispatchers.IO) { val r = runCatching { attempt.finish() }; if (c.isActive) c.resume(r) }
            }.getOrThrow()
            if (tab != null && tab in browser.tabs) browser.close(tab)
            if (!yes) throw BrainError("You said no, so nothing was connected")
            wanted = ""
        }
    }

    fun useKey(m: Maker, key: String, address: String = "") = connect(m) {
        if (m == Maker.OWN) {
            val url = Brain.address(address)
            if (Urls.host(url).isEmpty()) throw BrainError("That isn't an address")
            safe.put("own", url)
        } else if (key.isBlank()) throw BrainError("Paste a key first")
        withContext(Dispatchers.IO) { safe.keep(m.name, key.trim().ifEmpty { null }) }
    }

    private var connecting: Job? = null
    private fun connect(m: Maker, prepare: suspend () -> Unit) {
        connecting?.cancel()
        trouble = null; busy = true
        connecting = scope.launch {
            try {
                prepare()
                val all = withContext(Dispatchers.IO) { build(m, "").models() }
                if (all.isEmpty() && m != Maker.OWN) throw BrainError("${m.label} has no model to use")
                models = all
                maker = m; safe.put("maker", m.name)
                choose(safe.text("model_${m.name}")?.takeIf { it in all } ?: all.firstOrNull())
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                trouble = (e as? BrainError)?.message ?: "${m.label} can't be reached"
                browser.notice = trouble
            } finally { busy = false }
        }
    }

    fun choose(id: String?) { model = id; maker?.let { safe.put("model_${it.name}", id) } }
    fun loadModels() { val m = maker ?: return; if (models.isEmpty()) scope.launch { runCatching { withContext(Dispatchers.IO) { build(m, "").models() } }.onSuccess { models = it } } }

    fun disconnect() {
        stop(); connecting?.cancel()
        val m = maker ?: return
        maker = null; model = null; models = emptyList(); safe.put("maker", null)
        scope.launch(Dispatchers.IO) { if (m == Maker.CHATGPT) chatGpt.signOut() else safe.keep(m.name, null) }
    }

    // Flying

    fun start(goal: String, aloud: Boolean = false) {
        val text = goal.trim().ifEmpty { return }
        val m = maker ?: return; val id = model ?: return
        if (browser.current?.info?.private == true || browser.privacy.here) { browser.notice = "Pilot doesn't work in private tabs"; return }
        // A follow-up knows what was just found out.
        val before = flight?.takeIf { it.over && !it.failed }
        stop()
        recent.remove(text); recent.add(0, text); while (recent.size > 6) recent.removeAt(recent.lastIndex)
        safe.put("recent", JSONArray(recent.toList()).toString())
        val f = Flight(text, aloud)
        if (before != null) f.past += "Earlier the user asked: ${before.goal.take(300)}. You answered: ${before.result?.take(1500)}"
        flight = f
        launch(f, build(m, id))
    }

    /** A flight over a made-up shop kept in the app, with its steps written beforehand: no account, no model, nothing leaves the phone. The rules that ask first are the real ones. */
    fun rehearse() {
        if (browser.current?.info?.private == true || browser.privacy.here) { browser.notice = "Pilot doesn't work in private tabs"; return }
        stop()
        scope.launch {
            val shop = practice ?: withContext(Dispatchers.IO) { runCatching { Practice(context) }.getOrNull() }?.also { practice = it } ?: return@launch
            browser.open(shop.address); stage = browser.current
            withTimeoutOrNull(40_000) { while (stage?.let { it.progress < 1f || it.port == null } == true) delay(60) }
            val f = Flight(Practice.GOAL, false); flight = f
            launch(f, Practice.Script())
        }
    }

    private fun launch(f: Flight, b: Brain) {
        val aloud = f.aloud
        brain = b
        job = scope.launch {
            try { f.result = fly(f, b) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                f.failed = true
                f.result = (e as? BrainError)?.message ?: "${b.maker.label} can't be reached"
            } finally { f.question = null; browser.tabs.forEach { t -> t.onPilot = null; t.port?.postMessage(JSONObject().put("type", "land")) } }
            if (aloud && !f.failed) speak(f.result.orEmpty())
        }
    }

    fun stop() { job?.cancel(); brain?.let { b -> scope.launch(Dispatchers.IO) { b.stop() } }; brain = null; voice?.stop(); flight = null; stage?.let { t -> stage = null; if (t in browser.tabs) browser.close(t) } }

    private suspend fun fly(f: Flight, brain: Brain): String {
        var tab = browser.current
        var muddled = 0
        for (n in 1..PilotRules.STEPS) {
            // Never works behind the user's back: another tab in front pauses the flight.
            tab = follow(tab)
            if (tab?.info?.private == true) throw BrainError("Pilot doesn't work in private tabs")
            val page = tab?.let { look(it) }
            val said = think(f, brain, page)
            val move = parse(said)
            if (move == null) { if (++muddled > 2) throw BrainError("${brain.model} doesn't follow Pilot's steps. Choose another model"); f.past += "Your last reply wasn't one JSON object. Reply with only that."; continue }
            if (move.act == "done") return move.text.ifEmpty { move.say.ifEmpty { "Done" } }
            f.steps += move.say.ifEmpty { move.act }
            if (move.act == "ask") {
                val a = settle(f, Question(move.text.ifEmpty { "What should I do?" }, Question.Kind.ANSWER)) ?: return "Stopped"
                f.past += "You asked: ${move.text}. The user answered: $a"; continue
            }
            val blank = Sight(tab?.info?.url.orEmpty(), "", "", emptyList())
            val what = describe(move, page)
            when (val v = PilotRules.judge(move, page ?: blank, f.goal, Urls.host(browser.searchEngine.template))) {
                is Verdict.No -> { f.past += "$what: not possible. ${v.reason}"; continue }
                is Verdict.Ask -> if (settle(f, Question(v.question, Question.Kind.ALLOW)) == null) { f.past += "$what: the user said no. Don't try it again."; continue }
                is Verdict.Yours -> { if (settle(f, Question(v.request, Question.Kind.YOURS)) == null) return "Stopped"; f.past += "The user took care of the private field themselves."; continue }
                Verdict.Fine -> {}
            }
            // The user may have gone elsewhere while deciding.
            if (tab != null && browser.current != tab) { f.past += "$what: put off, because the user looked at another tab."; continue }
            val port = tab?.port
            f.past += "$what: " + take(move, tab, page)
            // These lead somewhere else, so give the new page time to begin on a slow network.
            tab = arrive(tab, move.enter || move.act in setOf("open", "search", "back") || move.act == "click" && page?.items?.find { it.id == move.id }?.link?.startsWith("http") == true, port)
        }
        throw BrainError("That took more than ${PilotRules.STEPS} steps, so Pilot stopped")
    }

    /** Waits out a per-minute limit instead of giving up. A longer one is told to the user. */
    private suspend fun think(f: Flight, brain: Brain, page: Sight?): String {
        repeat(4) {
            try { return withContext(Dispatchers.IO) { brain.ask(PilotRules.SYSTEM, PilotRules.prompt(f.goal, f.past, page)) } } catch (e: BrainError) {
                if (e.wait == 0 || e.wait > 70 || it == 3) throw e
                f.steps += "${brain.maker.label} allows a few steps a minute. Going on in ${e.wait} s"
                delay(e.wait * 1000L)
            }
        }
        error("unreachable")
    }

    private suspend fun settle(f: Flight, q: Question): String? { f.question = q; return try { q.reply.await() } finally { f.question = null } }

    /** A page opened by the one being worked on is part of the job. Any other tab isn't. */
    private suspend fun follow(tab: Tab?): Tab? {
        if (tab == null) return browser.current
        val now = browser.current
        if (now != null && now != tab && now.opener == tab.info.id) return now
        if (tab !in browser.tabs) throw BrainError("The tab was closed, so Pilot stopped")
        if (now != tab) snapshotFlow { browser.current == tab || tab !in browser.tabs }.first { it }
        if (tab !in browser.tabs) throw BrainError("The tab was closed, so Pilot stopped")
        return tab
    }

    /** Waits for whatever a step set off: a new page, or a change on this one. */
    private suspend fun arrive(from: Tab?, leaves: Boolean, port: Any?): Tab? {
        val left = leaves && from != null && withTimeoutOrNull(4_000) { while (from.progress == 1f && from.port === port && browser.current == from) delay(60); true } == true
        // A page that is already on its way is waited for below. Otherwise the step gets a moment to show what it did.
        if (!left) delay(450)
        val tab = browser.current.takeIf { from == null || it?.opener == from.info.id } ?: from ?: return null
        withTimeoutOrNull(12_000) { while (tab.progress < 1f || tab.port == null) delay(60) }
        delay(250)
        return tab
    }

    private suspend fun say(tab: Tab, m: JSONObject, limit: Long): Pair<JSONObject, String>? {
        val port = tab.port ?: return null
        val mine = ++turn
        return withTimeoutOrNull(limit) {
            suspendCancellableCoroutine { c ->
                tab.onPilot = { r, url -> if (r.optInt("turn") == mine && c.isActive) { tab.onPilot = null; c.resume(r to url) } }
                port.postMessage(m.put("turn", mine))
            }
        }
    }

    private suspend fun look(tab: Tab): Sight? {
        val (r, url) = say(tab, JSONObject().put("type", "look"), 5_000) ?: return null
        val all = r.optJSONArray("items") ?: JSONArray()
        return Sight(url, r.optString("title"), r.optString("text"), (0 until all.length()).map { all.getJSONObject(it) }.map {
            Item(it.getInt("id"), it.optString("kind"), it.optString("label"), it.optString("value"), it.optString("link"), it.optBoolean("secret"), it.optBoolean("sends"), it.optBoolean("search"))
        }, r.optBoolean("more"))
    }

    private suspend fun take(m: Move, tab: Tab?, page: Sight?): String {
        when (m.act) {
            "open" -> { go(tab, m.text); return "opened" }
            "search" -> { go(tab, browser.searchEngine.template.replace("%s", withContext(Dispatchers.IO) { URLEncoder.encode(m.text, "UTF-8") })); return "searched" }
            "back" -> { if (tab?.canGoBack != true) return "there is no page to go back to"; browser.back(); return "went back" }
        }
        val item = page?.items?.find { it.id == m.id }
        val ask = JSONObject().put("type", "act").put("act", m.act).put("id", m.id).put("text", m.text).put("enter", m.enter).put("label", item?.label.orEmpty()).put("secret", item?.secret == true)
        // No answer usually means the step led to a new page, which takes the old one's script with it.
        val r = say(tab ?: return "there is no page", ask, 5_000) ?: return "done"
        return r.first.optString("result").let { if (it == "ok") "done" else it.take(200) }
    }

    private fun go(tab: Tab?, url: String) { if (tab == null) browser.open(url) else browser.navigate(url) }

    private fun describe(m: Move, page: Sight?): String {
        val name = page?.items?.find { it.id == m.id }?.label?.take(80)
        return when (m.act) { "click" -> "Tapped “$name”"; "type" -> "Typed “${m.text.take(120)}” into “$name”"; "scroll" -> "Scrolled ${m.text}"; "open" -> "Open ${m.text.take(200)}"; "search" -> "Search for “${m.text}”"; else -> m.act }
    }

    private fun speak(text: String) {
        val old = voice
        if (old != null) { old.speak(text.take(TextToSpeech.getMaxSpeechInputLength()), TextToSpeech.QUEUE_FLUSH, null, "pilot"); return }
        voice = TextToSpeech(context) { ok -> scope.launch { if (ok == TextToSpeech.SUCCESS) voice?.speak(text.take(TextToSpeech.getMaxSpeechInputLength()), TextToSpeech.QUEUE_FLUSH, null, "pilot") } }
    }

    companion object {
        /** The step in a reply, even with words or a code fence around it. */
        fun parse(said: String): Move? {
            var from = said.indexOf('{')
            while (from >= 0) {
                var depth = 0; var quoted = false; var i = from
                while (i < said.length) {
                    val c = said[i]
                    if (quoted) { if (c == '\\') i++ else if (c == '"') quoted = false } else when (c) { '"' -> quoted = true; '{' -> depth++; '}' -> if (--depth == 0) break }
                    i++
                }
                if (i >= said.length) return null
                val o = runCatching { JSONObject(said.substring(from, i + 1)) }.getOrNull()
                val act = o?.optString("act").orEmpty()
                if (o != null && act.isNotEmpty()) return Move(act.lowercase(), o.optInt("id", -1), if (o.isNull("text")) "" else o.optString("text"), o.optBoolean("enter"), if (o.isNull("say")) "" else o.optString("say").take(120))
                from = said.indexOf('{', from + 1)
            }
            return null
        }
    }
}
