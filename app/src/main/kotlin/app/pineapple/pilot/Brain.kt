package app.pineapple.pilot

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Whose model thinks for Pilot. Claude and Google don't allow their subscriptions to be used in other apps, so those take a key. */
enum class Maker(val label: String, val detail: String, val base: String, val keys: String = "") {
    GEMINI("Gemini", "Free to start. A key from Google, no card needed", "https://generativelanguage.googleapis.com/v1beta/openai", "https://aistudio.google.com/apikey"),
    CHATGPT("ChatGPT", "Sign in and use the plan you already have", "https://api.openai.com/v1"),
    CLAUDE("Claude", "With an API key from Anthropic", "https://api.anthropic.com/v1", "https://platform.claude.com/settings/keys"),
    OPENAI("OpenAI key", "Pay as you go, without a ChatGPT plan", "https://api.openai.com/v1", "https://platform.openai.com/api-keys"),
    OPENROUTER("OpenRouter", "One key for many models", "https://openrouter.ai/api/v1", "https://openrouter.ai/settings/keys"),
    GROK("Grok", "With an API key from xAI", "https://api.x.ai/v1", "https://console.x.ai"),
    DEEPSEEK("DeepSeek", "With an API key from DeepSeek", "https://api.deepseek.com", "https://platform.deepseek.com/api_keys"),
    MISTRAL("Mistral", "With an API key from Mistral", "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys"),
    GROQ("Groq", "With an API key from Groq", "https://api.groq.com/openai/v1", "https://console.groq.com/keys"),
    OWN("Your provider", "Any OpenAI-compatible address, or Ollama, LM Studio and llama.cpp", "http://127.0.0.1:11434/v1");

    /** In the list, where it is one choice among many. */
    val title get() = if (this == OWN) "Another provider or your own" else label
    /** The model that turns speech into text, for makers who have one of its own. Gemini's ordinary models listen themselves. */
    val ears get() = when (this) { GROQ -> "whisper-large-v3"; OPENAI -> "gpt-4o-transcribe"; MISTRAL -> "voxtral-mini-latest"; else -> null }
    val responses get() = this == CHATGPT || this == OPENAI
}

/** A failure worth showing as it is. */
class BrainError(message: String, val signedOut: Boolean = false, /** Seconds until it is worth asking again. */ val wait: Int = 0) : IOException(message)

/** Keys and sign-ins, locked with a key that never leaves the phone's secure hardware. */
class Safe(context: Context) {
    private val prefs = context.getSharedPreferences("pilot", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("pilot", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("pilot", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun secret(name: String): String? = prefs.getString("s_$name", null)?.let { saved ->
        runCatching {
            val b = Base64.decode(saved, Base64.NO_WRAP)
            String(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12))
        }.getOrNull()
    }
    fun keep(name: String, value: String?) {
        if (value == null) return prefs.edit().remove("s_$name").apply()
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        prefs.edit().putString("s_$name", Base64.encodeToString(c.iv + c.doFinal(value.toByteArray()), Base64.NO_WRAP)).apply()
    }
    fun has(name: String) = prefs.contains("s_$name")
    fun text(name: String): String? = prefs.getString(name, null)
    fun put(name: String, value: String?) = prefs.edit().putString(name, value).apply()
}

/** Asks a model. Every maker gets the same two texts and gives one text back, so any of them, however small, can fly. */
open class Brain(val maker: Maker, val base: String, val model: String, private val bearer: () -> String?) {
    @Volatile private var open: HttpURLConnection? = null
    fun stop() { runCatching { open?.disconnect() } }

    /** Blocking. */
    open fun ask(system: String, prompt: String): String {
        val body = body(system, prompt)
        val c = connect(if (maker.responses) "$base/responses" else if (maker == Maker.CLAUDE) "$base/messages" else "$base/chat/completions")
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            check(c)
            return if (maker.responses) c.inputStream.bufferedReader().useLines(::streamed) else answer(JSONObject(c.inputStream.bufferedReader().use { it.readText() }))
        } finally { c.disconnect(); open = null }
    }

    /** Blocking. What was said in a WAV file. The model given to this brain must be one that hears. */
    fun hear(wav: ByteArray, words: String = ""): String {
        if (maker == Maker.GEMINI) return listenTo(wav)
        val line = "pineapple" + java.util.UUID.randomUUID().toString().replace("-", "")
        fun field(name: String, value: String) = "--$line\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n"
        val head = (field("model", model) + (if (words.isEmpty() || maker == Maker.MISTRAL) "" else field("prompt", words)) + "--$line\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n").toByteArray()
        val tail = "\r\n--$line--\r\n".toByteArray()
        val c = connect("$base/audio/transcriptions")
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.readTimeout = 40_000
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$line")
            c.setFixedLengthStreamingMode(head.size + wav.size + tail.size)
            c.outputStream.use { it.write(head); it.write(wav); it.write(tail) }
            check(c)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optString("text").trim()
        } finally { c.disconnect(); open = null }
    }

    private fun listenTo(wav: ByteArray): String {
        val c = connect("$base/chat/completions")
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.readTimeout = 40_000
            c.setRequestProperty("Content-Type", "application/json")
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text", app.pineapple.core.Dictation.LISTEN)).put(JSONObject().put("type", "input_audio").put("input_audio", JSONObject().put("data", Base64.encodeToString(wav, Base64.NO_WRAP)).put("format", "wav")))
            c.outputStream.use { it.write(JSONObject().put("model", model).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", parts))).toString().toByteArray()) }
            check(c)
            return answer(JSONObject(c.inputStream.bufferedReader().use { it.readText() })).trim()
        } finally { c.disconnect(); open = null }
    }

    internal fun body(system: String, prompt: String): JSONObject {
        fun said(role: String, text: String) = JSONObject().put("role", role).put("content", text)
        return JSONObject().put("model", model).apply {
            when {
                maker.responses -> put("instructions", system).put("input", JSONArray().put(said("user", prompt))).put("store", false).put("stream", true)
                maker == Maker.CLAUDE -> put("system", system).put("max_tokens", 2000).put("messages", JSONArray().put(said("user", prompt)))
                else -> {
                    put("messages", JSONArray().put(said("system", system)).put(said("user", prompt))).put("stream", false)
                    // OpenRouter sets aside money for the longest answer allowed, and refuses if a small balance can't cover it.
                    if (maker == Maker.OPENROUTER) put("max_tokens", 4000)
                }
            }
        }
    }

    internal fun answer(r: JSONObject): String {
        if (maker == Maker.CLAUDE) return r.optJSONArray("content")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") } }.orEmpty()
        return r.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.let { if (it.isNull("content")) "" else it.optString("content") }.orEmpty()
    }

    internal fun streamed(lines: Sequence<String>): String {
        val out = StringBuilder()
        for (line in lines) {
            val data = line.removePrefix("data:").trim().takeIf { line.startsWith("data:") && it.startsWith("{") } ?: continue
            val e = JSONObject(data)
            when (e.optString("type")) {
                "response.output_text.delta" -> out.append(e.optString("delta"))
                "response.completed" -> return out.toString()
                "response.failed", "error" -> throw BrainError((e.optJSONObject("response")?.optJSONObject("error") ?: e.optJSONObject("error") ?: e).optString("message").ifEmpty { "${maker.label} stopped halfway" })
                "response.incomplete" -> throw BrainError("${maker.label} stopped halfway")
            }
        }
        // The line was cut. Half a step must never be taken.
        throw BrainError("The connection to ${maker.label} was cut")
    }

    /** Blocking. What can be chosen, the likeliest first. Empty if the maker has no list. */
    fun models(): List<String> {
        // OpenRouter shows its list to anyone, so the key is tried on its own.
        if (maker == Maker.OPENROUTER) { val k = connect("$base/key"); try { check(k) } finally { k.disconnect(); open = null } }
        val c = connect("$base/models")
        try {
            if (maker == Maker.OWN && c.responseCode in setOf(404, 405)) return emptyList()
            check(c)
            val said = c.inputStream.bufferedReader().use { it.readText() }.trim()
            return listed(if (said.startsWith("[")) JSONObject().put("data", JSONArray(said)) else JSONObject(said))
        } finally { c.disconnect(); open = null }
    }

    internal fun listed(r: JSONObject): List<String> {
        fun JSONArray?.all() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
        if (maker == Maker.CHATGPT && r.has("models")) return r.optJSONArray("models").all().filter { it.optString("visibility") == "list" }.map { it.optString("slug") }.filter { it.isNotEmpty() }.distinct()
        val ids = r.optJSONArray("data").all().sortedByDescending { it.optLong("created") }.map { it.optString("id").removePrefix("models/") }.filter { it.isNotEmpty() }.distinct()
        val talks = Regex("embed|audio|tts|image|whisper|realtime|live|transcri|moderation|dall|sora|veo|imagen|lyria|aqa|search|codex|instruct|robotics|computer|native", RegexOption.IGNORE_CASE)
        val silent = Regex("embed|whisper|tts|audio|voxtral|imag|video|ocr|moderation|guard|orpheus", RegexOption.IGNORE_CASE)
        val chat = when (maker) {
            Maker.OWN, Maker.OPENROUTER -> ids
            Maker.GROK, Maker.DEEPSEEK, Maker.MISTRAL, Maker.GROQ -> ids.filter { !silent.containsMatchIn(it) }
            else -> ids.filter { !talks.containsMatchIn(it) && (maker != Maker.OPENAI || it.startsWith("gpt") || it.startsWith("o")) }
        }
        // Quick ones first: a flight is many short questions.
        val quick = when (maker) { Maker.CLAUDE -> "sonnet"; Maker.GEMINI -> "flash"; Maker.OPENAI -> "mini"; Maker.DEEPSEEK -> "flash"; Maker.MISTRAL -> "mistral-small"; Maker.GROQ -> "gpt-oss"; else -> return chat }
        return chat.sortedBy { if (quick in it && "lite" !in it) 0 else 1 }
    }

    private fun connect(to: String): HttpURLConnection {
        val url = URL(to)
        val key = bearer()
        // A key must never cross the network in the open. A model at home usually has none.
        if (url.protocol != "https" && !key.isNullOrEmpty() && !near(url.host)) throw BrainError("That address isn't encrypted, so the key was not sent")
        return (url.openConnection() as HttpURLConnection).apply {
            open = this
            instanceFollowRedirects = false; connectTimeout = 10_000; readTimeout = 90_000
            setRequestProperty("Accept", if (maker.responses) "text/event-stream, application/json" else "application/json")
            if (!key.isNullOrEmpty()) if (maker == Maker.CLAUDE) setRequestProperty("x-api-key", key) else setRequestProperty("Authorization", "Bearer $key")
            if (maker == Maker.CLAUDE) setRequestProperty("anthropic-version", "2023-06-01")
        }
    }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code == 200) return
        val said = runCatching { c.errorStream?.bufferedReader()?.use { it.readText().take(20_000) } }.getOrNull().orEmpty()
        val why = runCatching { JSONObject(said.trim().removeSurrounding("[", "]")).let { o -> o.optJSONObject("error")?.optString("message") ?: listOf("error", "message", "detail").firstNotNullOfOrNull { o.opt(it) as? String } } }.getOrNull().orEmpty().take(300)
        throw when (code) {
            401 -> BrainError(if (maker == Maker.CHATGPT) "ChatGPT needs you to sign in again" else "${maker.label} didn't accept the key", true)
            403 -> BrainError(why.ifEmpty { "${maker.label} doesn't allow this" })
            404 -> BrainError(why.ifEmpty { "${maker.label} doesn't know the model $model" })
            429 -> BrainError("${maker.label}: ${why.ifEmpty { "you have reached your limit for now" }}", wait = pause(c.getHeaderField("Retry-After"), said))
            in 500..599 -> BrainError("${maker.label} is having trouble. Try again in a moment")
            else -> BrainError(why.ifEmpty { "${maker.label} answered with an error ($code)" })
        }
    }

    companion object {
        /** Free plans allow a few questions a minute, so a short wait is normal. */
        fun pause(header: String?, said: String) = (header?.trim()?.toDoubleOrNull() ?: Regex("(?:retry in |retryDelay\"\\s*:\\s*\")([\\d.]+)s").find(said)?.groupValues?.get(1)?.toDoubleOrNull() ?: 15.0).let { kotlin.math.ceil(it).toInt() + 1 }.coerceAtLeast(1)
        fun near(host: String) = host == "127.0.0.1" || host == "localhost" || host == "::1"
        /** What someone typed, as an address. Names on the internet get https, a bare server gets the usual /v1. */
        fun address(typed: String): String {
            val t = typed.trim().trimEnd('/').removeSuffix("/chat/completions")
            val host = t.substringBefore('/').substringBefore(':')
            val url = if ("://" in t) t else if ('.' !in host || host.endsWith(".local") || host.matches(Regex("[\\d.]+"))) "http://$t" else "https://$t"
            return if ('/' in url.substringAfter("://")) url else "$url/v1"
        }
    }
}
