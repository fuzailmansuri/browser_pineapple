package app.pineapple.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.AtomicFile
import app.pineapple.core.Favorite
import app.pineapple.core.Space
import app.pineapple.core.TabInfo
import app.pineapple.core.Visit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Saved(val spaces: List<Space>, val tabs: List<TabInfo>, val favorites: Map<String, List<Favorite>>, val space: String, val current: String?, val states: Map<String, String>)

/** Open tabs live in one small file, history in SQLite. Private tabs reach neither. */
class Store(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "tabs.json"))

    fun load(): Saved? = runCatching {
        val o = JSONObject(String(file.readFully()))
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
        object : SQLiteOpenHelper(context, "history.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE visits(url TEXT PRIMARY KEY, title TEXT NOT NULL, count INTEGER NOT NULL, last INTEGER NOT NULL)")
            override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = Unit
        }.writableDatabase
    }

    fun visit(url: String, now: Long) {
        db.execSQL("INSERT INTO visits VALUES(?, '', 1, ?) ON CONFLICT(url) DO UPDATE SET count = count + 1, last = excluded.last", arrayOf<Any>(url, now))
        db.execSQL("DELETE FROM visits WHERE last < ?", arrayOf<Any>(now - 180L * 24 * 60 * 60 * 1000))
    }

    fun title(url: String, title: String) { db.update("visits", ContentValues().apply { put("title", title) }, "url = ?", arrayOf(url)) }

    fun visits(limit: Int = 3000): List<Visit> = db.rawQuery("SELECT url, title, count, last FROM visits ORDER BY last DESC LIMIT $limit", null).use { c ->
        buildList { while (c.moveToNext()) add(Visit(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3))) }
    }

    fun forget(url: String) { db.delete("visits", "url = ?", arrayOf(url)) }

    fun clearHistory() { db.delete("visits", null, null) }
}
