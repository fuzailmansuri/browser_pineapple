package app.pineapple.browser

import org.mozilla.geckoview.TranslationsController
import android.graphics.drawable.Icon
import android.content.pm.ShortcutManager
import android.content.pm.ShortcutInfo
import org.mozilla.geckoview.GeckoRuntimeSettings
import androidx.compose.runtime.mutableFloatStateOf
import app.pineapple.Transfers
import app.pineapple.Transfer
import kotlin.coroutines.resume
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import app.pineapple.hdr.VideoRequest
import app.pineapple.core.YouTube
import app.pineapple.core.isVideoName
import app.pineapple.core.Stream
import android.Manifest
import android.app.ActivityManager
import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import app.pineapple.core.Shortcut
import android.os.SystemClock
import app.pineapple.PlaybackService
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pineapple.core.Favorite
import app.pineapple.core.Space
import app.pineapple.core.Suggest
import app.pineapple.core.TabInfo
import app.pineapple.core.Tabs
import app.pineapple.core.Names
import app.pineapple.core.Urls
import app.pineapple.core.Visit
import app.pineapple.hdr.HdrActivity
import app.pineapple.hdr.Playable
import app.pineapple.hdr.Saving
import app.pineapple.hdr.YouTubeClient
import app.pineapple.hdr.saveVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.util.UUID

class LinkMenu(val link: String?, val image: String?, val video: String?)

/** All browser state. The UI reads it; only this class touches engine sessions. */
class Browser(internal val context: Context, internal val scope: CoroutineScope, internal val store: Store, engine: () -> Engine) {
    val engine by lazy(engine)
    internal val prefs = context.getSharedPreferences("pineapple", Context.MODE_PRIVATE)

    val spaces = mutableStateListOf<Space>()
    val tabs = mutableStateListOf<Tab>()
    val favorites = mutableStateMapOf<String, List<Favorite>>()
    var space by mutableStateOf("")
        internal set
    var current by mutableStateOf<Tab?>(null)
        internal set
    var fullScreen by mutableStateOf(false)
        internal set
    var ask by mutableStateOf<Ask?>(null)
        internal set
    var menu by mutableStateOf<LinkMenu?>(null)
    internal var message by mutableStateOf<Pair<String, (() -> Unit)?>?>(null)
    /** A short message, optionally with a way to take the last action back. */
    var notice: String?
        get() = message?.first
        set(v) { message = v?.let { it to null } }
    /** What the button beside a notice says. */
    var actionLabel by mutableStateOf("Undo")
        internal set
    internal fun offer(text: String, label: String = "Undo", action: () -> Unit) { actionLabel = label; message = text to action }
    val undo get() = message?.second

    /** Small pictures of pages, for swiping and the overview. In memory only. */
    val previews = mutableStateMapOf<String, Bitmap>()
    var view: GeckoView? = null
    val icons = mutableStateMapOf<String, Bitmap>()
    var visits by mutableStateOf<List<Visit>>(emptyList())
        internal set
    /** What the search bar offers before anything is typed. */
    var top by mutableStateOf<List<Visit>>(emptyList())
        internal set
    var host: Host? = null
    /** False only while the opening screen is up, so the opening starts when it can be seen. */
    var revealed by mutableStateOf(true)
    /** Set when a notification asks for the downloads list. */
    var showDownloads by mutableStateOf(false)

    var searchEngine by mutableStateOf(SearchEngine.entries.find { it.name == prefs.getString("search", null) } ?: SearchEngine.GOOGLE)
        internal set
    /** Words that search one site, such as `!w` for Wikipedia. */
    var shortcuts by mutableStateOf(prefs.getString("shortcuts", null)?.let(::parseShortcuts) ?: Shortcut.STARTERS)
        internal set

    /** How far the page is pulled down, in pixels. */
    var pull by mutableFloatStateOf(0f)

    /** Closed since the app started, latest last. In memory only, and never private tabs. */
    val closed = mutableStateListOf<Pair<TabInfo, GeckoSession.SessionState?>>()

    var textSize by mutableFloatStateOf(prefs.getFloat("text", 1f))
        internal set

    var httpsOnly by mutableStateOf(prefs.getBoolean("https", false))
        internal set

    /** A download button on the videos in pages. */
    var saveButton by mutableStateOf(prefs.getBoolean("saveButton", true))
        internal set

    /** Whose name servers look up site addresses. */
    var dns by mutableStateOf(PrivateDns.entries.firstOrNull { it.name == prefs.getString("dns", null) } ?: PrivateDns.PHONE)
        internal set

    val pilot by lazy { app.pineapple.pilot.Pilot(context, scope, this) }

    val privacy = PrivateRules(context, prefs) { current?.info?.private == true }

    val switches = Switches(prefs)
    internal val archive = TabArchive(File(context.filesDir, "archive.json"))
    /** Tabs closed for being old, newest first. */
    var archived by mutableStateOf(emptyList<Archived>())
        internal set
    internal val openedApps = HashMap<String, Long>()
    internal val offeredApps = HashSet<String>()

    internal val asks = ArrayDeque<Ask>()
    internal val lastTab = HashMap<String, String>()
    internal var saving: Job? = null

    init {
        val saved = store.load()
        archived = archive.load()
        if (store.damaged) scope.launch { notice = if (saved == null) "Your open tabs couldn't be read. The file is kept, in case it can be repaired" else "Your open tabs couldn't be read, so the ones from last time are back" }
        if (saved == null || saved.spaces.isEmpty()) {
            spaces.add(Space(newId(), "Personal", 0))
            favorites[spaces[0].id] = STARTERS
            space = spaces[0].id
        } else {
            spaces.addAll(saved.spaces)
            favorites.putAll(saved.favorites)
            space = saved.space.takeIf { id -> spaces.any { it.id == id } } ?: spaces[0].id
            val stale = if (switches.closeOld.on) archiveOld(saved) else emptySet()
            leave(saved.tabs.filter { it.id in stale }.map { Urls.host(it.url) })
            saved.tabs.filter { it.id !in stale }.forEach { t -> tabs.add(Tab(t).apply { restore(saved.states[t.id]) }) }
            current = tabs.find { it.id == saved.current }
            current?.let { t -> BitmapFactory.decodeFile(File(context.cacheDir, "pages/${t.id}.jpg").path, SMALL)?.let { previews[t.id] = it } }
        }
    }
    internal val born = System.currentTimeMillis()

    fun spaceOf(id: String = space) = spaces.first { it.id == id }
    fun list(id: String = space) = Tabs.ordered(tabs.map { it.info }, id).map { i -> tabs.first { it.id == i.id } }

    // Opening and moving between tabs

    /** Call once the UI is up. Wakes the last tab, unless a link is about to open in its place. */
    fun start(link: Boolean, engine: Boolean = true) {
        if (started) return
        if (engine) { this.engine.saveButton = saveButton; connectEngine(); started = true; applySettings(); forgetLeft() }
        if (!link) current?.let(::select)
        // Nothing to open yet, so get a page process ready for the first thing that is.
        if (engine && !link && current == null) this.engine.runtime.warmUp()
        refreshVisits()
        scope.launch(Dispatchers.IO) {
            // Left behind when the app was closed halfway through showing a picture or saving a video.
            listOfNotNull(context.cacheDir, context.externalCacheDir).flatMap { it.listFiles().orEmpty().toList() }
                .filter { (it.name == "photo" || it.name.startsWith("saving-") || it.name == "uploads-private") && it.lastModified() < born }.forEach { it.deleteRecursively() }
        }
        scope.launch { withContext(Dispatchers.IO) { laterFile.load() }.let { saved -> if (later.isEmpty()) later = saved } }
        if (engine) scope.launch { delay(2_000); addons = Addons(this@Browser.engine, ::enqueue, { notice = it }) { show(newTab(it, false)) } }
        if (engine) scope.launch { delay(15_000); checkForUpdate() }
        scope.launch {
            // Icons seen before, so favourites and tabs never start as bare letters.
            val known = withContext(Dispatchers.IO) { iconDir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.take(80).mapNotNull { f -> BitmapFactory.decodeFile(f.path)?.let { f.name to it } } }
            known.forEach { (host, icon) -> icons.putIfAbsent(host, icon) }
            val ids = tabs.map { it.id }
            withContext(Dispatchers.IO) { shotDir.listFiles().orEmpty().filter { it.nameWithoutExtension !in ids }.forEach { it.delete() } }
            // The ones the home page shows first; the rest once the first page has had its time.
            val near = list().map { it.id }.take(6)
            loadShots(near)
            delay(2_500)
            loadShots((ids - near.toSet()).take(24))
        }
    }

    private suspend fun loadShots(ids: List<String>) = ids.forEach { id ->
        val p = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(shot(id).path, SMALL) } ?: return@forEach
        if (tabs.any { it.id == id }) previews.putIfAbsent(id, p)
    }

    internal fun connectEngine() {
        engine.onOptions = { engine.closePanel(); blockerSettings() }
        engine.openTab = { url ->
            engine.closePanel()
            val session = GeckoSession(GeckoSessionSettings.Builder().useTrackingProtection(true).suspendMediaWhenInactive(false).build())
            selectOnceOpen(newTab(url, false, session), session)
            session
        }
    }

    /** The engine must open a session it asked for before anything else touches it. */
    internal fun selectOnceOpen(tab: Tab, session: GeckoSession) {
        scope.launch { while (!session.isOpen && tab.session == session) delay(16); if (tab in tabs) select(tab) }
    }

    internal val shotDir by lazy { File(context.cacheDir, "pages").apply { mkdirs() } }
    internal fun shot(id: String) = File(shotDir, "$id.jpg")
    internal val iconDir by lazy { File(context.cacheDir, "icons").apply { mkdirs() } }

    /** False until the engine exists, so drawing the first frame never waits for it. */
    var started by mutableStateOf(false)
        internal set

    /** With [from], a private tab shares that private tab's sign-ins. */
    /** Counts pages asked for by name, from Settings or another app. The tab list and Settings step aside for each one. */
    var opened by mutableIntStateOf(0)
        internal set
    internal fun show(tab: Tab) { opened++; select(tab) }

    fun open(input: String, private: Boolean = false, background: Boolean = false, from: Tab? = null) {
        val tab = newTab(Urls.clean(Urls.fromInput(input, searchEngine.template, shortcuts)), private)
        if (private && from?.identity != null) tab.identity = from.identity
        if (!background) return show(tab)
        notice = "Opened in the background"
        // Loads while you keep reading, unless that would push out a page you may go back to.
        if (started && tabs.count { it.session != null } < maxLive) { wake(tab); tab.session?.setActive(false) }
    }

    /** Which space a site's links open in when another app sends them. Site to space. */
    var homes by mutableStateOf(prefs.getStringSet("homes", null).orEmpty().associate { it.substringBefore('|') to it.substringAfter('|') })
        internal set

    // Looking at a link without leaving the page

    /** A page in a sheet over the current one. It isn't a tab, and isn't in history, until it is kept. */
    var peeking by mutableStateOf<Tab?>(null)
        internal set
    internal var keeping = false

    fun privateTabs() = tabs.filter { it.info.private }

    val tor = Tor(context, scope)
    /** Private pages that wait here until Tor carries them. */
    internal val held = ArrayList<() -> Unit>()

    // Spaces

    /** The tab to go back to once the tab overview closes. */
    internal var waiting: Tab? = null

    /** Material or glass. */
    init { app.pineapple.ui.hour = app.pineapple.ui.Hour.entries.find { it.name == prefs.getString("hour", null) } ?: app.pineapple.ui.Hour.PHONE }
    var look by mutableStateOf(app.pineapple.ui.Look.entries.find { it.name == prefs.getString("look", null) } ?: app.pineapple.ui.Look.MATERIAL)
        internal set

    /** Down the page the glass bar steps aside, as in Safari. Going up, reaching the top or a new page brings it back. */
    var small by mutableStateOf(false)
    internal var turned = 0

    var webSuggestions by mutableStateOf(prefs.getBoolean("webSuggest", true))
        internal set

    /** A newer version than this one, once found. */
    var update by mutableStateOf<String?>(null)
        internal set
    val version: String get() = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** Asks GitHub once a day. Security fixes in the engine arrive only with a new version, so this matters. */
    var looksForUpdates by mutableStateOf(prefs.getBoolean("looksForUpdates", true))
        internal set

    // One site

    // Sites that are forgotten when their last tab closes

    /** Sites that must work without scripts. */
    var scriptless by mutableStateOf(prefs.getStringSet("scriptless", null).orEmpty().toSet())
        internal set

    var fleeting by mutableStateOf(prefs.getStringSet("fleeting", null).orEmpty().toSet())
        internal set

    var addons by mutableStateOf<Addons?>(null)
        internal set

    internal val laterFile = LaterFile(File(context.filesDir, "later.json"))
    var later by mutableStateOf<List<Later>>(emptyList())
        internal set

    /** Asked once, at the first playback, when the reason for it is audible. */
    internal fun askNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33 || prefs.getBoolean("asked", false)) return
        prefs.edit().putBoolean("asked", true).apply()
        host?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) {}
    }

    fun answered() { ask = asks.removeFirstOrNull() }

    // Sessions

    internal fun newTab(url: String, private: Boolean, session: GeckoSession? = null, opener: String? = null): Tab {
        val tab = Tab(TabInfo(newId(), space, url, private = private, lastUsed = System.currentTimeMillis()))
        tab.opener = opener
        if (session != null) { tab.session = session; connect(tab, session) }
        tabs.add(tab)
        return tab
    }

    /** Tabs kept in memory; the rest sleep and restore where they were. More memory, more tabs. */
    internal val maxLive by lazy {
        val gb = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem / 1e9
        when { gb < 5 -> 4; gb < 7 -> 6; gb < 10 -> 8; else -> 10 }
    }

    /** Android asks for this whenever the app has been away for a while, not only when memory is short, so recent tabs stay. */
    fun trimMemory(urgent: Boolean) {
        sleepExcess(if (urgent) 1 else 3)
        val near = (listOfNotNull(current) + list().sortedByDescending { it.info.lastUsed }.take(6)).map { it.id }
        previews.keys.filter { it !in near }.forEach(previews::remove)
        trimmed = true
    }
    internal var trimmed = false

    internal var onScreen = true

    /** Hidden pages stop drawing and slow their timers; audio keeps playing. */
    fun visible(on: Boolean) {
        onScreen = on
        if (on && started) {
            // Its process may have been ended while nobody was looking.
            current?.takeIf { it.session == null }?.let(::wake)
            if (trimmed) { trimmed = false; scope.launch { loadShots(tabs.map { it.id }.filter { it !in previews }.take(24)) } }
        }
        if (privateTabs().isNotEmpty()) { if (!on) privacy.left() else if (privacy.returned()) burn() }
        privacy.watchCopies(on)
        // Every page, not only the one in front: one still active keeps talking to the system and stops Android from resting the app.
        if (on) (peeking ?: current)?.session?.takeIf { it.isOpen }?.setActive(true)
        else (tabs + listOfNotNull(peeking)).forEach { t -> t.session?.takeIf { it.isOpen }?.setActive(false) }
    }

    fun find(text: String, back: Boolean = false, done: (Int, Int) -> Unit) {
        val finder = current?.session?.finder ?: return
        finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL
        finder.find(text, if (back) GeckoSession.FINDER_FIND_BACKWARDS else GeckoSession.FINDER_FIND_FORWARD).accept({ r -> if (r != null) done(if (r.found) r.current else 0, r.total) }, {})
    }

    /** When a page last scrolled. */
    var scrolled by androidx.compose.runtime.mutableLongStateOf(0L)
        internal set

    var remembers by mutableStateOf(prefs.getBoolean("remember", true))
        internal set

    /** A page's video on its way to Downloads. [choices] is null while they are being looked up. */
    class PageSave(val title: String, val choices: List<app.pineapple.hdr.Choice>? = null, val failed: String? = null)
    var pageSave by mutableStateOf<PageSave?>(null)
        internal set
    internal var savingJob: kotlinx.coroutines.Job? = null

    /** Plays a video already saved on the phone. */
    fun openSaved(uri: String, name: String) { PlaybackService.pause(); openVideo(VideoRequest(null, Stream(uri, Stream.Kind.FILE), name.substringBeforeLast('.'), 0, space = spaceOf().color)) }

    internal fun refreshVisits() {
        scope.launch {
            val (all, best) = withContext(Dispatchers.IO) { store.visits().let { it to Suggest.rank("", it, System.currentTimeMillis()) } }
            visits = all; top = best
        }
    }

    /** Batches bursts of changes into one write. */
    internal fun save() {
        saving?.cancel()
        saving = scope.launch { delay(800); flush() }
    }

    /** One write at a time and in order, or an older list could bring closed tabs back. */
    internal val writing = Dispatchers.IO.limitedParallelism(1)

    fun flush() {
        val keep = tabs.filter { !it.info.private }
        val infos = keep.map { it.info }
        val states = keep.mapNotNull { t -> t.written()?.let { t.id to it } }
        val now = Saved(spaces.toList(), infos, favorites.toMap(), space, current?.takeIf { !it.info.private }?.id, emptyMap())
        // Turning page states into text is the slow part, so it stays off the main thread.
        scope.launch(writing) { store.save(Saved(now.spaces, now.tabs, now.favorites, now.space, now.current, states.associate { (id, text) -> id to text() })) }
    }

    internal companion object {
        /** Half the memory of a normal bitmap, and no difference to see at this size. */
        val SMALL = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val STARTERS = listOf(Favorite("https://m.youtube.com", "YouTube"), Favorite("https://mail.google.com", "Gmail"), Favorite("https://github.com", "GitHub"), Favorite("https://en.wikipedia.org", "Wikipedia"))
        fun newId() = UUID.randomUUID().toString().take(8)
    }
}