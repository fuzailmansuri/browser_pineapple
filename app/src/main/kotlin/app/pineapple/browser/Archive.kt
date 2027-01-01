package app.pineapple.browser

import android.util.AtomicFile
import app.pineapple.core.TabInfo
import app.pineapple.core.Tabs
import app.pineapple.core.Urls
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A tab that was closed for being old, with what it takes to bring it back as it was. */
class Archived(val tab: TabInfo, val state: String?)

/** Tabs closed for being old wait here, across restarts. Private tabs are never in it. */
class TabArchive(file: File) {
    private val file = AtomicFile(file)

    fun load(): List<Archived> = if (!file.baseFile.exists()) emptyList() else runCatching {
        JSONArray(String(file.readFully())).let { a -> (0 until a.length()).map(a::getJSONObject) }.map { o ->
            Archived(TabInfo(o.getString("id"), o.getString("space"), o.getString("url"), o.getString("title"), false, false, o.getLong("used")), o.optString("state").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    /** False when it couldn't be written, and then nothing may be taken from the open tabs. */
    @Synchronized
    fun save(all: List<Archived>): Boolean = runCatching {
        val a = JSONArray(all.map { JSONObject().put("id", it.tab.id).put("space", it.tab.space).put("url", it.tab.url).put("title", it.tab.title).put("used", it.tab.lastUsed).put("state", it.state.orEmpty()) })
        val out = file.startWrite()
        try { out.write(a.toString().toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }.isSuccess

    companion object { const val MOST = 500 }
}

/** Moves the tabs unused for a day out of [saved] and returns their ids. Newest first, and the list has an end. */
internal fun Browser.archiveOld(saved: Saved): Set<String> {
    val stale = Tabs.stale(saved.tabs, saved.current, System.currentTimeMillis())
    if (stale.isEmpty()) return emptySet()
    // A new tab nothing was ever opened in has nothing to keep.
    val gone = saved.tabs.filter { it.id in stale && it.url.isNotEmpty() && it.url != "about:blank" }.map { Archived(it, saved.states[it.id]) }.sortedByDescending { it.tab.lastUsed }
    val all = (gone + archived.filter { a -> gone.none { it.tab.id == a.tab.id } }).take(TabArchive.MOST)
    if (!archive.save(all)) return emptySet()
    archived = all
    return stale
}

fun Browser.restore(which: List<Archived>) {
    var last: Tab? = null
    which.asReversed().filter { a -> a in archived && tabs.none { it.id == a.tab.id } }.forEach { a ->
        val info = a.tab.copy(space = a.tab.space.takeIf { id -> spaces.any { it.id == id } } ?: space, lastUsed = System.currentTimeMillis())
        last = Tab(info).also { it.restore(a.state); tabs.add(it) }
    }
    forgetArchived(which)
    if (which.size == 1) last?.let(::show)
}

fun Browser.forgetArchived(which: List<Archived>) {
    archived = archived - which.toSet()
    val now = archived
    // The open tabs are written first, on the same queue, so a restored tab is always in one of the two files.
    flush()
    scope.launch(writing) { archive.save(now) }
}

internal fun Browser.forgetArchivedSite(host: String) = archived.filter { Urls.host(it.tab.url) == host }.let { if (it.isNotEmpty()) forgetArchived(it) }
