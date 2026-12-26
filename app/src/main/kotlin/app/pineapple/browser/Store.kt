package app.pineapple.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.AtomicFile
import app.pineapple.core.Changes
import app.pineapple.core.Favorite
import app.pineapple.core.Space
import app.pineapple.core.TabInfo
import app.pineapple.core.TextSearch
import app.pineapple.core.History
import app.pineapple.core.Visit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Saved(val spaces: List<Space>, val tabs: List<TabInfo>, val favorites: Map<String, List<Favorite>>, val space: String, val current: String?, val states: Map<String, String>)

class Found(val url: String, val title: String, val snippet: String)

/** Open tabs live in one small file, history in SQLite. Private tabs reach neither. */
class Store(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "tabs.json"))

    /** The last list that was read without trouble. */
    private val spare = File(context.filesDir, "tabs.last.json")
    /** Set when the open tabs couldn't be read and older ones were used, or none. */
    var damaged = false
        private set

    /** A damaged file is put aside, never written over, and the last good one is used. */
    fun load(): Saved? {
        if (!file.baseFile.exists() && !spare.exists()) return null
        read { file.readFully() }?.let { s -> runCatching { file.baseFile.copyTo(spare, true) }; return s }
        damaged = true
        runCatching { if (file.baseFile.exists()) file.baseFile.copyTo(File(context.filesDir, "tabs.damaged.json"), true) }
        return read { spare.readBytes() }
    }

    private fun read(bytes: () -> ByteArray): Saved? = runCatching {
        val o = JSONObject(String(bytes()))
        val states = HashMap<String, String>()
        Saved(
            o.getJSONArray("spaces").objects().map { Space(it.getString("id"), it.getString("name"), it.getInt("color"), it.optBoolean("own")) },
            o.getJSONArray("tabs").objects().map { t ->
                t.optString("state").takeIf { it.isNotEmpty() }?.let { states[t.getString("id")] = it }
                TabInfo(t.getString("id"), t.getString("space"), t.getString("url"), t.getString("title"), t.getBoolean("pinned"), false, t.getLong("used"))
            },
            o.getJSONObject("favorites").let { f -> f.keys().asSequence().associateWith { k -> f.getJSONArray(k).objects().map { Favorite(it.getString("url"), it.getString("title")) } } },
            o.getString("space"),
            o.optString("current").ifEmpty { null },
            states,
        )
    }.getOrNull()

    @Synchronized
    fun save(s: Saved) {
        val o = JSONObject()
            .put("spaces", JSONArray(s.spaces.map { JSONObject().put("id", it.id).put("name", it.name).put("color", it.color).put("own", it.ownLogins) }))
            .put("tabs", JSONArray(s.tabs.map { JSONObject().put("id", it.id).put("space", it.space).put("url", it.url).put("title", it.title).put("pinned", it.pinned).put("used", it.lastUsed).put("state", s.states[it.id].orEmpty()) }))
            .put("favorites", JSONObject(s.favorites.mapValues { (_, l) -> JSONArray(l.map { JSONObject().put("url", it.url).put("title", it.title) }) }))
            .put("space", s.space).put("current", s.current.orEmpty())
        val out = file.startWrite()
        try { out.write(o.toString().toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    private val db by lazy {
        object : SQLiteOpenHelper(context, "history.db", null, 3) {
            // Reading never waits for writing, and a visit costs no wait for the disk.
            init { setWriteAheadLoggingEnabled(true) }
            override fun onOpen(db: SQLiteDatabase) { db.execSQL("PRAGMA synchronous = NORMAL") }
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE visits(url TEXT PRIMARY KEY, title TEXT NOT NULL, count INTEGER NOT NULL, last INTEGER NOT NULL)")
                onUpgrade(db, 1, 3)
            }
            override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
                db.execSQL("CREATE INDEX visits_last ON visits(last)")
                if (from < 2) db.execSQL("CREATE TABLE pages(id INTEGER PRIMARY KEY, url TEXT NOT NULL UNIQUE, keys TEXT NOT NULL, since INTEGER NOT NULL, seen INTEGER NOT NULL)")
                if (from < 2) db.execSQL("CREATE VIRTUAL TABLE texts USING fts4(title, body, tokenize=unicode61)")
                db.execSQL("CREATE INDEX pages_seen ON pages(seen)")
            }
        }.writableDatabase
    }

    /** Built from the whole history the first time it is needed, then kept in step with every change below. */
    private var index: History? = null
    private val indexing = Any()

    /** Best matches from all of history for what has been typed so far. Null when the fast search isn't available. */
    fun suggest(query: String, now: Long, limit: Int): List<Visit>? {
        val ids = synchronized(indexing) { ready()?.rank(query, now, limit) } ?: return null
        return ids.toList().mapNotNull { id -> db.rawQuery("SELECT url, title, count, last FROM visits WHERE rowid = $id", null).use { c -> if (c.moveToFirst()) Visit(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3)) else null } }
    }

    fun warmSuggestions() { synchronized(indexing) { ready() } }

    private fun ready(): History? = index ?: History.open()?.also { h ->
        db.rawQuery("SELECT rowid, url, title, count, last FROM visits", null).use { c -> while (c.moveToNext()) h.put(c.getLong(0), Visit(c.getString(1), c.getString(2), c.getInt(3), c.getLong(4))) }
        index = h
    }

    /** Copies one row's new state into the index. */
    private fun reindex(url: String) = synchronized(indexing) {
        val h = index ?: return@synchronized
        db.rawQuery("SELECT rowid, url, title, count, last FROM visits WHERE url = ?", arrayOf(url)).use { c -> if (c.moveToFirst()) h.put(c.getLong(0), Visit(c.getString(1), c.getString(2), c.getInt(3), c.getLong(4))) }
    }

    private fun dropIndex() = synchronized(indexing) { index?.close(); index = null }

    fun visit(url: String, now: Long) {
        db.execSQL("INSERT INTO visits VALUES(?, '', 1, ?) ON CONFLICT(url) DO UPDATE SET count = count + 1, last = excluded.last", arrayOf<Any>(url, now))
        reindex(url)
    }

    fun title(url: String, title: String) { db.update("visits", ContentValues().apply { put("title", title) }, "url = ?", arrayOf(url)); reindex(url) }

    fun visits(limit: Int = 3000): List<Visit> = db.rawQuery("SELECT url, title, count, last FROM visits ORDER BY last DESC LIMIT $limit", null).use { c ->
        buildList { while (c.moveToNext()) add(Visit(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3))) }
    }

    /** Adds history from another browser. Importing the same file twice changes nothing. */
    fun addVisits(all: Collection<Visit>) {
        db.beginTransaction()
        try {
            db.compileStatement("INSERT INTO visits VALUES(?, ?, ?, ?) ON CONFLICT(url) DO UPDATE SET count = max(count, excluded.count), last = max(last, excluded.last), title = CASE WHEN title = '' THEN excluded.title ELSE title END").use { s ->
                all.forEach { v -> s.bindString(1, v.url); s.bindString(2, v.title); s.bindLong(3, v.count.toLong()); s.bindLong(4, v.last); s.executeInsert() }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction(); dropIndex() }
    }

    /** Which of these addresses are in history. */
    fun visited(urls: Array<String>): BooleanArray = db.compileStatement("SELECT count(*) FROM visits WHERE url = ?").use { s -> BooleanArray(urls.size) { i -> s.bindString(1, urls[i]); s.simpleQueryForLong() > 0 } }

    /** All history whose title or address contains [query], however old. */
    fun findVisits(query: String, limit: Int): List<Visit> {
        val like = "%" + query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        return db.rawQuery("SELECT url, title, count, last FROM visits WHERE title LIKE ?1 ESCAPE '\\' OR url LIKE ?1 ESCAPE '\\' ORDER BY last DESC LIMIT $limit", arrayOf(like)).use { c ->
            buildList { while (c.moveToNext()) add(Visit(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3))) }
        }
    }

    fun forget(url: String) {
        synchronized(indexing) {
            db.rawQuery("SELECT rowid FROM visits WHERE url = ?", arrayOf(url)).use { c -> if (c.moveToFirst()) index?.remove(c.getLong(0)) }
            db.delete("visits", "url = ?", arrayOf(url))
        }
        dropPages("url = ?", url.substringBefore('#'))
    }

    fun clearHistory() { db.delete("visits", null, null); dropIndex(); db.delete("pages", null, null); db.delete("texts", null, null) }

    private fun dropPages(where: String, vararg args: String) {
        db.execSQL("DELETE FROM texts WHERE docid IN (SELECT id FROM pages WHERE $where)", args)
        db.delete("pages", where, args)
    }

    /**
     * Saves a page's text and returns the passages that are new since the last visit.
     * Visits within half an hour count as one, so reloading does not hide what was just marked.
     */
    @Synchronized
    fun remember(address: String, title: String, passages: List<String>, now: Long): List<Int> {
        val url = address.substringBefore('#')
        val keys = passages.map(Changes::key)
        val old = db.rawQuery("SELECT id, keys, since, seen FROM pages WHERE url = ?", arrayOf(url)).use { c -> if (c.moveToFirst()) Old(c.getLong(0), c.getString(1), c.getString(2)) else null }
        val halves = old?.keys?.split('|') ?: listOf("", "")
        val sameVisit = old != null && now - old.since.toLong() < 30 * 60 * 1000L
        // First half: the page as it was before this visit. Second half: as it is now.
        val before = if (sameVisit) halves[0] else halves[1]
        db.beginTransaction()
        try {
            val values = ContentValues().apply { put("url", url); put("keys", before + "|" + keys.joinToString(",")); put("since", if (sameVisit) old!!.since.toLong() else now); put("seen", now) }
            val id = old?.id?.also { db.update("pages", values, "id = ?", arrayOf(it.toString())) } ?: db.insertOrThrow("pages", null, values)
            db.delete("texts", "docid = ?", arrayOf(id.toString()))
            db.insertOrThrow("texts", null, ContentValues().apply { put("docid", id); put("title", title); put("body", passages.joinToString("\n")) })
            dropPages("id NOT IN (SELECT id FROM pages ORDER BY seen DESC LIMIT 1500)")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return Changes.fresh(before.split(',').mapNotNullTo(HashSet()) { it.toIntOrNull() }, passages)
    }

    private class Old(val id: Long, val keys: String, val since: String)

    /** Pages whose text contains the words, most recent first. */
    fun search(input: String, limit: Int): List<Found> {
        val q = TextSearch.query(input) ?: return emptyList()
        return db.rawQuery("SELECT p.url, texts.title, snippet(texts, '', '', '…', 1, 14) FROM texts JOIN pages p ON p.id = texts.docid WHERE texts MATCH ? ORDER BY p.seen DESC LIMIT $limit", arrayOf(q)).use { c ->
            buildList { while (c.moveToNext()) add(Found(c.getString(0), c.getString(1), c.getString(2).replace('\n', ' '))) }
        }
    }
}
