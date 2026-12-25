package app.pineapple.pilot

import android.content.Context
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** A made-up shop served by the phone to itself, so Pilot can be seen working without an account. */
class Practice(private val context: Context) {
    private val door = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val address = "http://127.0.0.1:${door.localPort}/"

    init {
        thread(isDaemon = true, name = "practice") {
            while (!door.isClosed) runCatching {
                door.accept().use { p ->
                    p.soTimeout = 3000
                    val path = p.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrElse(1) { "/" }.substringBefore('?')
                    val name = when (path) { "/" -> "shop"; "/find" -> "find"; "/kettle" -> "kettle"; "/bought" -> "bought"; else -> null }
                    val body = name?.let { context.assets.open("practice/$it.html").use { f -> f.readBytes() } } ?: ByteArray(0)
                    val style = if (name == null) ByteArray(0) else context.assets.open("practice/head.html").use { it.readBytes() }
                    p.getOutputStream().write("HTTP/1.1 ${if (name == null) "404 Not Found" else "200 OK"}\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Length: ${style.size + body.size}\r\n\r\n".toByteArray() + style + body)
                }
            }
        }
    }

    /** Stands in for a model. It reads the same page a model would, and its steps are judged by the same rules. */
    class Script : Brain(Maker.OWN, "", "practice", { null }) {
        private var misses = 0
        override fun ask(system: String, prompt: String): String {
            Thread.sleep(900)
            val past = prompt.substringBefore("PAGE\n"); val page = prompt.substringAfter("PAGE\n")
            fun id(label: String) = Regex("\\[(\\d+)] \\w+ [^\\n]*" + Regex.escape(label)).find(page)?.groupValues?.get(1)?.toInt() ?: -1
            fun step(say: String, act: String, id: Int = -1, text: String = "", enter: Boolean = false) = JSONObject().put("say", say).put("act", act).put("id", id).put("text", text).put("enter", enter).toString()
            return when {
                "Order placed" in page -> step("", "done", text = "Done. I found the Glass kettle for ₹1,499 and ordered it after you said yes.\n\nThis was practice: the shop is made up and nothing was bought.")
                "the user said no" in past -> step("", "done", text = "The Glass kettle costs ₹1,499 and has a two year warranty. You said no, so I didn't buy it.\n\nThis was practice: the shop is made up.")
                id("Buy now") >= 0 -> step("Buying the kettle", "click", id("Buy now"))
                id("Glass kettle") >= 0 -> step("Opening the one under ₹2,000", "click", id("Glass kettle"))
                id("Search the shop") >= 0 -> step("Searching for a glass kettle", "type", id("Search the shop"), "glass kettle", true)
                // A slow phone may still be drawing the page.
                misses++ < 6 -> { Thread.sleep(1500); step("Waiting for the shop", "scroll", text = "down") }
                else -> step("", "done", text = "The practice shop didn't open. Try once more.")
            }
        }
    }

    companion object { const val GOAL = "Find a glass kettle under ₹2,000 and buy it" }
}
