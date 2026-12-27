package app.pineapple

import app.pineapple.pilot.Brain
import app.pineapple.pilot.BrainError
import app.pineapple.pilot.ChatGpt
import app.pineapple.pilot.Maker
import app.pineapple.pilot.Pilot
import app.pineapple.browser.Tor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PilotTest {
    @Test fun pilotReadsReplies() {
        assertEquals("click", Pilot.parse("{\"act\":\"click\",\"id\":3}")!!.act)
        val m = Pilot.parse("Sure {here}!\n```json\n{\"say\":\"Typing\",\"act\":\"type\",\"id\":2,\"text\":\"a } \\\" {b\",\"enter\":true}\n``` done")!!
        assertEquals("a } \" {b", m.text); assertEquals(2, m.id); assertTrue(m.enter)
        assertEquals("", Pilot.parse("{\"act\":\"back\",\"text\":null}")!!.text)
        for (bad in listOf("", "no", "{\"act\":\"cl", "{}", "{\"say\":\"x\"}")) assertNull(bad, Pilot.parse(bad))
    }

    @Test fun aCutAnswerIsNeverAStep() {
        val b = Brain(Maker.CHATGPT, "https://x", "m") { "k" }
        val d = "data: {\"type\":\"response.output_text.delta\",\"delta\":\"{}\"}"
        assertEquals("{}", b.streamed(sequenceOf("event: x", d, "", "data: {\"type\":\"response.completed\"}")))
        assertThrows(BrainError::class.java) { b.streamed(sequenceOf(d)) }
        assertThrows(BrainError::class.java) { b.streamed(sequenceOf(d, "data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"message\":\"Limit\"}}}")) }
    }

    @Test fun everyMakerGetsItsOwnShape() {
        fun body(m: Maker) = Brain(m, "https://x", "m") { null }.body("S", "P")
        assertEquals("S", body(Maker.CLAUDE).getString("system")); assertEquals("S", body(Maker.CHATGPT).getString("instructions"))
        assertEquals(false, body(Maker.CHATGPT).getBoolean("store")); assertEquals(2, body(Maker.OWN).getJSONArray("messages").length())
        val claude = Brain(Maker.CLAUDE, "https://x", "m") { null }
        assertEquals("ab", claude.answer(JSONObject("{\"content\":[{\"type\":\"thinking\",\"thinking\":\"z\"},{\"type\":\"text\",\"text\":\"a\"},{\"type\":\"text\",\"text\":\"b\"}]}")))
        assertEquals("", Brain(Maker.OWN, "http://x", "m") { null }.answer(JSONObject("{\"choices\":[{\"message\":{\"content\":null}}]}")))
        val list = JSONObject("{\"data\":[{\"id\":\"models/gemini-9-pro\"},{\"id\":\"models/gemini-9-flash\"},{\"id\":\"models/gemini-embedding\"}]}")
        assertEquals(listOf("gemini-9-flash", "gemini-9-pro"), Brain(Maker.GEMINI, "https://x", "m") { null }.listed(list))
    }

    @Test fun anyProviderFits() {
        for ((typed, meant) in listOf("127.0.0.1:11434" to "http://127.0.0.1:11434/v1", "mac.local:1234/" to "http://mac.local:1234/v1", "api.together.xyz" to "https://api.together.xyz/v1",
            "https://api.z.ai/api/paas/v4/" to "https://api.z.ai/api/paas/v4", "https://a.example/v1/chat/completions" to "https://a.example/v1")) assertEquals(meant, Brain.address(typed))
        fun serve(vararg replies: Pair<Int, String>, look: (Brain) -> Unit) = java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { s ->
            Thread { runCatching { for ((code, text) in replies) s.accept().use { p -> val r = p.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) Unit; p.getOutputStream().write("HTTP/1.1 $code X\r\nConnection: close\r\nContent-Length: ${text.length}\r\n\r\n$text".toByteArray()) } } }.start()
            look(Brain(Maker.OWN, "http://127.0.0.1:${s.localPort}/v1", "") { "k" })
        }
        serve(200 to "[{\"id\":\"a/b\"}]") { assertEquals(listOf("a/b"), it.models()) }
        serve(404 to "") { assertEquals(emptyList<String>(), it.models()) }
        serve(400 to "{\"error\":\"Incorrect API key\"}") { b -> assertEquals("Incorrect API key", assertThrows(BrainError::class.java) { b.models() }.message) }
        val list = JSONObject("{\"data\":[{\"id\":\"whisper-9\"},{\"id\":\"llama-instruct\"},{\"id\":\"openai/gpt-oss-9\"}]}")
        assertEquals(listOf("openai/gpt-oss-9", "llama-instruct"), Brain(Maker.GROQ, "https://x", "m") { null }.listed(list))
    }

    @Test fun practiceFollowsTheRealRules() {
        val s = app.pineapple.pilot.Practice.Script(); val goal = app.pineapple.pilot.Practice.GOAL; val at = "http://127.0.0.1:5000/"
        fun next(past: List<String>, vararg items: app.pineapple.core.Item, text: String = ""): Pair<app.pineapple.core.Move, app.pineapple.core.Verdict> {
            val page = app.pineapple.core.Sight(at, "", text, items.toList()); val m = Pilot.parse(s.ask("", app.pineapple.core.PilotRules.prompt(goal, past, page)))!!
            return m to app.pineapple.core.PilotRules.judge(m, page, goal)
        }
        val search = app.pineapple.core.Item(1, "searchbox", "Search the shop", search = true); val kettle = app.pineapple.core.Item(2, "link", "Glass kettle ₹1,499", link = at + "kettle"); val buy = app.pineapple.core.Item(3, "button", "Buy now", sends = true)
        assertEquals(app.pineapple.core.Verdict.Fine, next(emptyList(), search).second)
        assertEquals(app.pineapple.core.Verdict.Fine, next(emptyList(), kettle).second)
        assertTrue(next(emptyList(), buy).second is app.pineapple.core.Verdict.Ask)
        assertTrue(next(listOf("Tapped “Buy now”: the user said no. Don't try it again."), buy).first.text.contains("didn't buy"))
        assertEquals("done", next(emptyList(), text = "Order placed").first.act)
    }

    @Test fun aShortLimitIsWaitedOut() { assertEquals(13, Brain.pause("12", "")); assertEquals(21, Brain.pause(null, "Please retry in 19.4s.")); assertEquals(35, Brain.pause(null, "\"retryDelay\": \"34s\"")); assertEquals(16, Brain.pause(null, "")) }

    @Test fun recordingIsSentOnceAndRead() {
        val sound = app.pineapple.pilot.Ears.wav(ShortArray(1600) { (it % 7).toShort() })
        assertEquals(3244, sound.size); assertEquals("RIFF", String(sound, 0, 4)); assertEquals("WAVE", String(sound, 8, 4))
        java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { s ->
            var head = ""; var body = ByteArray(0)
            val t = kotlin.concurrent.thread {
                s.accept().use { c ->
                    val i = java.io.DataInputStream(c.getInputStream()); val h = StringBuilder()
                    while (!h.endsWith("\r\n\r\n")) h.append(i.readByte().toInt().toChar())
                    head = h.toString(); body = ByteArray(Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()); i.readFully(body)
                    val r = "{\"text\":\" Find a kettle. \"}"
                    c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${r.length}\r\nConnection: close\r\n\r\n$r".toByteArray())
                }
            }
            assertEquals("Find a kettle.", Brain(Maker.GROQ, "http://127.0.0.1:${s.localPort}/v1", Maker.GROQ.ears!!) { "secret" }.hear(sound, "Flipkart, ₹1,500")); t.join()
            assertTrue(head.startsWith("POST /v1/audio/transcriptions ")); assertTrue(head.contains("Authorization: Bearer secret"))
            val line = Regex("boundary=(\\S+)").find(head)!!.groupValues[1]; val said = String(body, Charsets.ISO_8859_1)
            assertTrue(said.contains("name=\"model\"\r\n\r\nwhisper-large-v3\r\n--$line\r\n")); assertTrue(said.endsWith("\r\n--$line--\r\n"))
            assertTrue(String(body).contains("name=\"prompt\"\r\n\r\nFlipkart, ₹1,500\r\n"))
            assertTrue(said.contains("filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n" + String(sound, Charsets.ISO_8859_1) + "\r\n--$line--"))
        }
    }

    @Test fun keysStayHome() {
        val e = assertThrows(BrainError::class.java) { Brain(Maker.OWN, "http://192.168.1.4:1234/v1", "m") { "key" }.models() }
        assertTrue(e.message!!.contains("not sent"))
    }

    @Test fun onlyOurOwnSignInIsAccepted() {
        fun at(q: String) = ChatGpt.callback("GET /auth/callback?$q HTTP/1.1", "S")
        assertEquals("C" to "app_1", at("code=C&state=S&client_id=app_1"))
        assertEquals("C" to null, at("code=C&state=S"))
        assertEquals(null to null, at("error=access_denied&state=S"))
        for (bad in listOf("code=C&state=T", "code=C", "state=S", "code=C&code=D&state=S", "code=C&state=S&client_id=a%20b")) assertNull(bad, at(bad))
        assertNull(ChatGpt.callback("POST /auth/callback?code=C&state=S HTTP/1.1", "S"))
    }

    @Test fun torProgress() {
        assertEquals(45, Tor.percent("NOTICE BOOTSTRAP PROGRESS=45 TAG=requesting_descriptors SUMMARY=\"x\"")); assertEquals(0, Tor.percent(null)); assertEquals(0, Tor.percent("no"))
    }
}
