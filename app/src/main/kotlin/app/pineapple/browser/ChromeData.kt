package app.pineapple.browser

import android.database.sqlite.SQLiteDatabase
import android.text.Html
import android.util.JsonReader
import android.util.JsonToken
import app.pineapple.core.Favorite
import app.pineapple.core.Visit
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** Reads what Chrome lets out: a Google Takeout archive or its parts, a bookmarks page, or a computer's History database. */
class ChromeData(private val temp: File) {
    val visits = HashMap<String, Visit>()
    val bookmarks = LinkedHashMap<String, Favorite>()

    fun read(file: File) {
        val head = ByteArray(1024).let { b -> file.inputStream().use { i -> i.read(b).let { n -> String(b, 0, maxOf(n, 0), Charsets.UTF_8) } } }
        when {
            head.startsWith("PK") -> ZipFile(file).use { zip ->
                zip.entries().asSequence().filter { !it.isDirectory && (it.name.endsWith(".json", true) || it.name.endsWith(".html", true)) }.forEach { e ->
                    if (e.name.endsWith(".json", true)) runCatching { zip.getInputStream(e).use(::json) } else zip.getInputStream(e).use { page(it.reader().readText()) }
                }
            }
            head.startsWith("SQLite format 3") -> database(file)
            head.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("{") -> file.inputStream().use(::json)
            "NETSCAPE-Bookmark-file" in head -> page(file.readText())
        }
        if (visits.isEmpty() && bookmarks.isEmpty()) throw IOException("No Chrome history or bookmarks found in that file")
    }

    private fun add(url: String, title: String, count: Int, last: Long) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val old = visits[url]
        visits[url] = if (old == null) Visit(url, title, count, last) else Visit(url, if (last >= old.last && title.isNotEmpty()) title else old.title, old.count + count, maxOf(last, old.last))
    }

    /** Read as a stream, since years of history can be hundreds of megabytes. */
    private fun json(input: InputStream) {
        val r = JsonReader(input.bufferedReader()).apply { isLenient = true }
        if (r.peek() != JsonToken.BEGIN_OBJECT) return
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName().lowercase().replace('_', ' ')
            if ((name == "browser history" || name == "history") && r.peek() == JsonToken.BEGIN_ARRAY) { r.beginArray(); while (r.hasNext()) visit(r); r.endArray() } else r.skipValue()
        }
        r.endObject()
    }

    private fun visit(r: JsonReader) {
        var url = ""; var title = ""; var time = 0L; var count = 1
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (r.peek() == JsonToken.NULL) { r.nextNull(); continue }
            when (name) { "url" -> url = r.nextString(); "title" -> title = r.nextString(); "time_usec" -> time = r.nextString().toDouble().toLong() / 1000; "visit_count" -> count = r.nextInt().coerceAtLeast(1); else -> r.skipValue() }
        }
        r.endObject()
        add(url, title, count, time)
    }

    private fun page(html: String) {
        if (!html.take(1024).contains("NETSCAPE-Bookmark-file")) return
        LINK.findAll(html).forEach { m ->
            fun plain(s: String) = Html.fromHtml(s, 0).toString().trim()
            val url = plain(m.groupValues[1])
            if (url.startsWith("http://") || url.startsWith("https://")) bookmarks.getOrPut(url) { Favorite(url, plain(m.groupValues[2]).ifEmpty { url }) }
        }
    }

    private fun database(file: File) {
        // Opened as a copy: SQLite may write beside it.
        val copy = file.copyTo(File(temp, "history.sqlite"), true)
        try {
            SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                // Chrome counts microseconds from 1601.
                runCatching { db.rawQuery("SELECT url, title, visit_count, last_visit_time FROM urls WHERE hidden = 0", null).use { c -> while (c.moveToNext()) add(c.getString(0), c.getString(1).orEmpty(), c.getInt(2).coerceAtLeast(1), c.getLong(3) / 1000 - 11_644_473_600_000L) } }
                    .onFailure { throw IOException("That database isn't Chrome's history") }
            }
        } finally { SQLiteDatabase.deleteDatabase(copy) }
    }

    private companion object { val LINK = Regex("<A\\s[^>]*?HREF=\"([^\"]*)\"[^>]*>(.*?)</A>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)) }
}
