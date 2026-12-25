package app.pineapple.browser

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A page saved to read without a connection. */
class Later(val url: String, val title: String, val text: String)

/** The read-later list, newest first, in one small file. */
class LaterFile(private val file: File) {
    fun load(): List<Later> = runCatching { JSONArray(file.readText()).let { a -> (0 until a.length()).map(a::getJSONObject).map { Later(it.getString("url"), it.getString("title"), it.getString("text")) } } }.getOrDefault(emptyList())
    fun save(all: List<Later>) {
        val next = File(file.path + ".new")
        next.writeText(JSONArray(all.map { JSONObject().put("url", it.url).put("title", it.title).put("text", it.text) }).toString())
        next.renameTo(file)
    }
}
