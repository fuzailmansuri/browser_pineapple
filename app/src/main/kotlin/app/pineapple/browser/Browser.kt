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
import android.webkit.URLUtil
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
class Browser(private val context: Context, private val scope: CoroutineScope, private val store: Store, engine: () -> Engine) {
    val engine by lazy(engine)
    private val prefs = context.getSharedPreferences("pineapple", Context.MODE_PRIVATE)

    val spaces = mutableStateListOf<Space>()
    val tabs = mutableStateListOf<Tab>()
    val favorites = mutableStateMapOf<String, List<Favorite>>()
    var space by mutableStateOf("")
        private set
    var current by mutableStateOf<Tab?>(null)
        private set
    var fullScreen by mutableStateOf(false)
        internal set
    var ask by mutableStateOf<Ask?>(null)
        private set
    var menu by mutableStateOf<LinkMenu?>(null)
    private var message by mutableStateOf<Pair<String, (() -> Unit)?>?>(null)
    /** A short message, optionally with a way to take the last action back. */
    var notice: String?
        get() = message?.first
        set(v) { message = v?.let { it to null } }
    val undo get() = message?.second

    /** Small pictures of pages, for swiping and the overview. In memory only. */
    val previews = mutableStateMapOf<String, Bitmap>()
    var view: GeckoView? = null
    val icons = mutableStateMapOf<String, Bitmap>()
    var visits by mutableStateOf<List<Visit>>(emptyList())
        private set
    /** What the search bar offers before anything is typed. */
    var top by mutableStateOf<List<Visit>>(emptyList())
        private set
    var host: Host? = null
    /** False only while the opening screen is up, so the opening starts when it can be seen. */
    var revealed by mutableStateOf(true)
    /** Set when a notification asks for the downloads list. */
    var showDownloads by mutableStateOf(false)

    var searchEngine by mutableStateOf(SearchEngine.entries.find { it.name == prefs.getString("search", null) } ?: SearchEngine.GOOGLE)
        private set
    /** Words that search one site, such as `!w` for Wikipedia. */
    var shortcuts by mutableStateOf(prefs.getString("shortcuts", null)?.let(::parseShortcuts) ?: Shortcut.STARTERS)
        private set
    /** Adds, changes or, without [new], removes one. A word already in use moves to the new one. */
    fun changeShortcut(old: Shortcut?, new: Shortcut?) {
        shortcuts = shortcuts.filter { it != old && !it.word.equals(new?.word, true) } + listOfNotNull(new)
        prefs.edit().putString("shortcuts", JSONArray(shortcuts.map { JSONObject().put("word", it.word).put("name", it.name).put("to", it.template) }).toString()).apply()
    }

    fun chooseSearch(e: SearchEngine) { searchEngine = e; prefs.edit().putString("search", e.name).apply() }

    /** How far the page is pulled down, in pixels. */
    var pull by mutableFloatStateOf(0f)

    /** Closed since the app started, latest last. In memory only, and never private tabs. */
    val closed = mutableStateListOf<Pair<TabInfo, GeckoSession.SessionState?>>()

    var textSize by mutableFloatStateOf(prefs.getFloat("text", 1f))
        private set
    fun chooseTextSize(size: Float) { textSize = size; prefs.edit().putFloat("text", size).apply(); applySettings() }

    var httpsOnly by mutableStateOf(prefs.getBoolean("https", false))
        private set
    fun chooseHttpsOnly(on: Boolean) { httpsOnly = on; prefs.edit().putBoolean("https", on).apply(); applySettings() }

    /** A download button on the videos in pages. */
    var saveButton by mutableStateOf(prefs.getBoolean("saveButton", true))
        private set
    fun chooseSaveButton(on: Boolean) { saveButton = on; prefs.edit().putBoolean("saveButton", on).apply(); if (started) engine.saveButton = on }

    /** Whose name servers look up site addresses. */
    var dns by mutableStateOf(PrivateDns.entries.firstOrNull { it.name == prefs.getString("dns", null) } ?: PrivateDns.PHONE)
        private set
    fun chooseDns(to: PrivateDns) { dns = to; prefs.edit().putString("dns", to.name).apply(); applySettings() }

    private fun applySettings() {
        if (!started) return
        engine.runtime.settings.setAutomaticFontSizeAdjustment(false).setFontSizeFactor(context.resources.configuration.fontScale * textSize)
            .setAllowInsecureConnections(if (httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE)
        // Falls back to the phone's own look-ups, or hotel and train sign-in pages would never open.
        // Left alone until chosen, because the address stays set once written.
        dns.address?.let { engine.runtime.settings.setTrustedRecursiveResolverUri(it) }
        engine.runtime.settings.setTrustedRecursiveResolverMode(if (dns.address == null) GeckoRuntimeSettings.TRR_MODE_OFF else GeckoRuntimeSettings.TRR_MODE_FIRST)
    }

    val pilot by lazy { app.pineapple.pilot.Pilot(context, scope, this) }

    val privacy = PrivateRules(context, prefs) { current?.info?.private == true }

    private val asks = ArrayDeque<Ask>()
    private val lastTab = HashMap<String, String>()
    private var saving: Job? = null

    init {
        val saved = store.load()
        if (store.damaged) scope.launch { notice = if (saved == null) "Your open tabs couldn't be read. The file is kept, in case it can be repaired" else "Your open tabs couldn't be read, so the ones from last time are back" }
        if (saved == null || saved.spaces.isEmpty()) {
            spaces.add(Space(newId(), "Personal", 0))
            favorites[spaces[0].id] = STARTERS
            space = spaces[0].id
        } else {
            spaces.addAll(saved.spaces)
            favorites.putAll(saved.favorites)
            space = saved.space.takeIf { id -> spaces.any { it.id == id } } ?: spaces[0].id
            val stale = Tabs.stale(saved.tabs, saved.current, System.currentTimeMillis())
            leave(saved.tabs.filter { it.id in stale }.map { Urls.host(it.url) })
            saved.tabs.filter { it.id !in stale }.forEach { t -> tabs.add(Tab(t).apply { restore(saved.states[t.id]) }) }
            current = tabs.find { it.id == saved.current }
            current?.let { t -> BitmapFactory.decodeFile(File(context.cacheDir, "pages/${t.id}.jpg").path, SMALL)?.let { previews[t.id] = it } }
        }
    }
    private val born = System.currentTimeMillis()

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
                .filter { (it.name == "photo" || it.name.startsWith("saving-")) && it.lastModified() < born }.forEach { it.deleteRecursively() }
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

    private fun connectEngine() {
        engine.onOptions = { engine.closePanel(); blockerSettings() }
        engine.openTab = { url ->
            engine.closePanel()
            val session = GeckoSession(GeckoSessionSettings.Builder().useTrackingProtection(true).suspendMediaWhenInactive(false).build())
            selectOnceOpen(newTab(url, false, session), session)
            session
        }
    }

    /** The engine must open a session it asked for before anything else touches it. */
    private fun selectOnceOpen(tab: Tab, session: GeckoSession) {
        scope.launch { while (!session.isOpen && tab.session == session) delay(16); if (tab in tabs) select(tab) }
    }

    private val shotDir by lazy { File(context.cacheDir, "pages").apply { mkdirs() } }
    private fun shot(id: String) = File(shotDir, "$id.jpg")
    private val iconDir by lazy { File(context.cacheDir, "icons").apply { mkdirs() } }

    /** False until the engine exists, so drawing the first frame never waits for it. */
    var started by mutableStateOf(false)
        private set

    /** With [from], a private tab shares that private tab's sign-ins. */
    /** Counts pages asked for by name, from Settings or another app. The tab list and Settings step aside for each one. */
    var opened by mutableIntStateOf(0)
        internal set
    private fun show(tab: Tab) { opened++; select(tab) }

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
        private set
    fun chooseHome(host: String, to: String?) { homes = if (to == null) homes - host else homes + (host to to); prefs.edit().putStringSet("homes", homes.map { "${it.key}|${it.value}" }.toSet()).apply() }

    /** Moves to the space chosen for the address another app sent, if there is one and it still exists. */
    fun goHome(input: String): Boolean {
        val home = spaces.find { it.id == homes[Urls.host(input)] } ?: return false
        if (home.id != space) { space = home.id; notice = "Opened in ${home.name}" }
        return true
    }
    /** A link or search from another app. */
    fun openSent(input: String) { goHome(input); open(input) }

    /** Searches for words chosen on a page, beside it: going back returns to the page. */
    fun searchFor(words: String, from: Tab) {
        val text = words.trim().replace(Regex("\\s+"), " ").take(300)
        if (text.isEmpty()) return
        select(newTab(searchEngine.template.replace("%s", java.net.URLEncoder.encode(text, "UTF-8")), from.info.private, opener = from.id).also { if (from.info.private) it.identity = from.identity })
    }

    // Looking at a link without leaving the page

    /** A page in a sheet over the current one. It isn't a tab, and isn't in history, until it is kept. */
    var peeking by mutableStateOf<Tab?>(null)
        private set
    private var keeping = false

    fun peek(link: String) {
        val here = current ?: return
        endPeek(false)
        val tab = Tab(TabInfo(newId(), space, Urls.clean(link), private = here.info.private, lastUsed = System.currentTimeMillis()))
        if (here.info.private) tab.identity = here.identity
        tab.opener = here.id
        wake(tab)
        tab.session?.setActive(true)
        peeking = tab
    }

    fun endPeek(keep: Boolean) { keeping = keep; peeking = null }

    /** The sheet has let go of the page, so it can move to the main view or be closed. */
    fun peeked(tab: Tab) {
        if (!keeping) return sleep(tab, false)
        keeping = false
        tabs.add(tab)
        if (!tab.info.private && tab.info.url.startsWith("http")) scope.launch(Dispatchers.IO) { store.visit(tab.info.url, System.currentTimeMillis()); store.title(tab.info.url, tab.info.title) }
        select(tab)
    }

    fun copy(text: String, note: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(note, text))
        // Newer Android shows its own message.
        if (Build.VERSION.SDK_INT < 33) notice = "$note copied"
    }

    fun navigate(input: String) {
        val tab = current ?: return open(input)
        tab.session?.loadUri(Urls.clean(Urls.fromInput(input, searchEngine.template, shortcuts))) ?: open(input)
    }

    fun select(tab: Tab) {
        privacy.here = false
        waiting = null
        if (peeking != null) endPeek(false)
        exitFullScreen()
        if (tab != current && tab.session != null) reveal(tab)
        current?.takeIf { it != tab }?.session?.let { it.setActive(false); engine.setCurrent(it, false) }
        tab.info = tab.info.copy(lastUsed = System.currentTimeMillis())
        current = tab
        space = tab.info.space
        lastTab[space] = tab.id
        wake(tab)
        tab.session?.let { it.setActive(true); engine.setCurrent(it, true) }
        sleepExcess(maxLive)
        save()
    }

    /** Covers a live tab with its last picture until the engine has put it on screen, or for a moment if it never says so. */
    private fun reveal(tab: Tab) {
        tab.shown = false
        scope.launch { delay(500); tab.shown = true }
    }

    fun swipe(step: Int): Boolean {
        val next = Tabs.neighbour(tabs.map { it.info }, space, current?.id, step) ?: return false
        select(tabs.first { it.id == next.id })
        return true
    }

    /** Closes on the user's request, with a way back. */
    fun dismiss(closing: List<Tab>, note: String = "") {
        val gone = closing.filter { it in tabs }
        if (gone.isEmpty()) return
        val was = current
        val kept = gone.filter { !it.info.private }.map { Triple(tabs.indexOf(it), it.info, it.state) }
        val stopped = gone.filter { it.info.private }.sumOf { it.blocked.toIntOrNull() ?: 0 }
        closeAll(gone)
        // Private tabs are gone for good: a way back would mean something was kept.
        if (kept.isEmpty()) { notice = (if (gone.size == 1) "Private tab erased" else "${gone.size} private tabs erased") + if (stopped > 0) ". $stopped ads and trackers blocked" else ""; return }
        message = ((if (gone.size == 1) "Tab closed" else "${gone.size} tabs closed") + note) to {
            closed.removeAll { c -> kept.any { it.second.id == c.first.id } }
            kept.sortedBy { it.first }.forEach { (at, info, state) -> tabs.add(at.coerceIn(0, tabs.size), Tab(info).also { it.state = state }) }
            if (current?.id != was?.id) tabs.find { it.id == was?.id }?.let(::select)
            save()
        }
    }

    fun close(tab: Tab) = closeAll(listOf(tab))

    /** Takes every tab away first and only then opens a neighbour, so closing many never loads any of them. */
    private fun closeAll(gone: List<Tab>) {
        closed.addAll(gone.filter { !it.info.private && it.info.url.startsWith("http") }.map { it.info to it.state })
        while (closed.size > 50) closed.removeAt(0)
        val shown = current?.takeIf { it in gone }
        val order = shown?.let { list(it.info.space) }.orEmpty()
        val at = order.indexOf(shown)
        if (shown != null) { exitFullScreen(); fullScreen = false; current = null }
        tabs.removeAll(gone)
        val ended = gone.mapNotNull { it.identity }.toSet() - tabs.mapNotNull { it.identity }.toSet()
        gone.forEach { previews.remove(it.id); sleep(it, keepState = false) }
        if (privateTabs().isEmpty()) privacy.locked = false
        if (started) ended.forEach(engine.runtime.storageController::clearDataForSessionContext)
        if (ended.isNotEmpty()) scope.launch(Dispatchers.IO) { File(context.cacheDir, "photo").delete() }
        scope.launch(Dispatchers.IO) { gone.forEach { shot(it.id).delete() } }
        leave(gone.filter { !it.info.private }.map { Urls.host(it.info.url) })
        if (shown != null) {
            // After closing several, go home. After closing one, go to the page it came from or the one beside it.
            val next = if (gone.size > 1) null else tabs.find { it.id == shown.opener } ?: order.getOrNull(at + 1) ?: order.getOrNull(at - 1)
            if (next != null) select(next)
        }
        save()
    }

    fun privateTabs() = tabs.filter { it.info.private }

    val tor = Tor(context, scope)
    /** Private pages that wait here until Tor carries them. */
    private val held = ArrayList<() -> Unit>()

    /** Turns Tor on or off for private tabs. Open ones start again, so no page is half in the open. */
    fun chooseTor(on: Boolean) {
        privacy.chooseTor(on)
        val open = privateTabs().filter { it.session != null }
        open.forEach { sleep(it, true) }
        if (on) startTor() else { tor.stop(); held.clear(); engine.routeTor(false, 0) {} }
        current?.takeIf { it in open }?.let { wake(it); it.session?.setActive(true); engine.setCurrent(it.session!!, true) }
    }

    /** Closed first, opened when ready: at no moment can a private page go out in the open. */
    private fun startTor() {
        if (tor.progress != null) return
        engine.routeTor(true, 0) {}
        tor.start { engine.routeTor(true, tor.port) { scope.launch { held.toList().also { held.clear() }.forEach { it() } } } }
    }

    private fun viaTor(tab: Tab, load: () -> Unit) {
        if (!tab.info.private || !privacy.tor) return load()
        if (tor.ready) return load()
        startTor()
        held += load
    }

    fun startPrivate() { home(); privacy.here = true }

    /** Closes every private tab, in every space, with everything it stored and anything copied from it. */
    fun burn() {
        val all = privateTabs()
        if (current?.info?.private == true) home()
        val copied = privacy.wipeCopy()
        privacy.locked = false
        if (all.isEmpty()) { privacy.here = false; return }
        privacy.burns++
        dismiss(all)
        if (copied) notice += ". Clipboard cleared"
        privacy.here = false
    }

    /** Moves a normal page to a private tab and takes it out of history. Its sign-in, if any, stays behind in the normal tab's cookies. */
    fun makePrivate(tab: Tab) {
        val url = tab.info.url
        closeAll(listOf(tab))
        closed.removeAll { it.first.id == tab.id }
        scope.launch { withContext(Dispatchers.IO) { store.forget(url) }; refreshVisits() }
        open(url, true)
        notice = "Now private, and out of your history"
    }

    /** Opens a private page as a normal one, on request. */
    fun keep(tab: Tab) {
        val url = tab.info.url
        closeAll(listOf(tab))
        open(url)
    }

    /** Tabs in this space that look finished. */
    fun clutter(): List<Tab> = Tabs.clutter(tabs.map { it.info }, space, current?.id, System.currentTimeMillis()).let { ids -> tabs.filter { it.id in ids } }

    fun clearToday(id: String = space) = list(id).let { all -> dismiss(all.filter { !it.info.pinned }, if (all.any { it.info.pinned }) ". Pinned tabs stay" else "") }

    fun reopen() {
        val (info, state) = closed.removeLastOrNull() ?: return
        val tab = Tab(info.copy(space = info.space.takeIf { id -> spaces.any { it.id == id } } ?: space)).also { it.state = state }
        tabs.add(tab)
        select(tab)
    }

    fun savePdf(tab: Tab) {
        val name = tab.info.title.ifEmpty { Urls.host(tab.info.url) }.take(80) + ".pdf"
        notice = "Making a PDF"
        tab.session?.saveAsPdf()?.accept({ pdf ->
            if (pdf != null) Transfers.start(context, Transfer(name) { Transfers.save(context, name, "application/pdf") { uri -> pdf.use { i -> context.contentResolver.openOutputStream(uri)!!.use { i.copyTo(it) } } } })
        }, { scope.launch { notice = "This page can't be saved as a PDF" } })
    }

    /** The whole page as one picture, not only what fits on the screen. */
    fun savePicture(tab: Tab) {
        val from = view?.takeIf { it.session != null && it.session === tab.session } ?: return
        val name = tab.info.title.ifEmpty { Urls.host(tab.info.url) }.take(80) + ".png"
        fun failed() { scope.launch { notice = "This page is too long for one picture. Save it as a PDF instead" } }
        notice = "Making a picture"
        runCatching { from.captureFullPage() }.getOrNull()?.accept({ picture ->
            if (picture != null) Transfers.start(context, Transfer(name) { Transfers.save(context, name, "image/png") { uri -> context.contentResolver.openOutputStream(uri)!!.use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }; picture.recycle() } }) else failed()
        }, { failed() }) ?: failed()
    }

    /** Puts the page on the phone's home screen, if the launcher allows it. */
    fun pinToHome(tab: Tab) {
        val manager = context.getSystemService(ShortcutManager::class.java)
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(tab.info.url)).setClassName(context, "app.pineapple.MainActivity")
        val icon = icons[Urls.host(tab.info.url)]?.let(Icon::createWithBitmap) ?: Icon.createWithResource(context, app.pineapple.R.mipmap.ic_launcher)
        val name = tab.info.title.ifEmpty { Urls.host(tab.info.url) }.take(40)
        val asked = manager.isRequestPinShortcutSupported && runCatching { manager.requestPinShortcut(ShortcutInfo.Builder(context, tab.info.url).setShortLabel(name).setIcon(icon).setIntent(open).build(), null) }.getOrDefault(false)
        if (!asked) notice = "This launcher doesn't allow it"
    }

    fun home() { privacy.here = false; current?.session?.setActive(false); current = null; save() }

    fun pin(all: List<Tab>, on: Boolean) { all.forEach { it.info = it.info.copy(pinned = on) }; save() }
    fun togglePin(tab: Tab) { tab.info = tab.info.copy(pinned = !tab.info.pinned); save() }

    fun toggleFavorite(tab: Tab) {
        val all = favorites[tab.info.space].orEmpty()
        val there = all.any { it.url == tab.info.url }
        favorites[tab.info.space] = if (there) all.filter { it.url != tab.info.url } else all + Favorite(tab.info.url, tab.info.title.ifEmpty { Urls.host(tab.info.url) })
        save()
    }

    fun isFavorite(tab: Tab) = favorites[tab.info.space].orEmpty().any { it.url == tab.info.url }

    fun openFavorite(f: Favorite) = tabs.find { it.info.space == space && Urls.host(it.info.url) == Urls.host(f.url) && !it.info.private }?.let(::select) ?: open(f.url)

    // Spaces

    /** The tab to go back to once the tab overview closes. */
    private var waiting: Tab? = null
    /** Moves to a space without loading anything, for looking through several. [settle] opens its last tab. */
    fun lookAt(id: String) {
        if (id == space) return
        switchSpace(id, home = true)
        waiting = tabs.find { it.id == lastTab[id] }
    }
    fun settle() { waiting?.takeIf { current == null && it in tabs }?.let(::select); waiting = null }

    /** With [home], stays on the space's home instead of going back to its last tab. */
    fun switchSpace(id: String, home: Boolean = false) {
        if (id == space) return
        waiting = null
        current?.session?.setActive(false)
        space = id
        current = null
        if (!home) tabs.find { it.id == lastTab[id] }?.let(::select)
        save()
    }

    fun addSpace(name: String, color: Int, ownLogins: Boolean) {
        val s = Space(newId(), name.ifBlank { "Space ${spaces.size + 1}" }, color, ownLogins)
        spaces.add(s)
        switchSpace(s.id)
    }

    fun editSpace(id: String, name: String, color: Int) {
        val at = spaces.indexOfFirst { it.id == id }
        spaces[at] = spaces[at].copy(name = name.ifBlank { spaces[at].name }, color = color)
        save()
    }

    fun removeSpace(id: String) {
        if (spaces.size == 1) return
        val gone = spaceOf(id)
        if (space == id) switchSpace(spaces.first { it.id != id }.id)
        closeAll(tabs.filter { it.info.space == id })
        closed.removeAll { it.first.space == id }
        favorites.remove(id)
        homes.filterValues { it == id }.keys.forEach { chooseHome(it, null) }
        spaces.remove(gone)
        if (gone.ownLogins) engine.runtime.storageController.clearDataForSessionContext(id)
        save()
    }

    // Page actions

    fun forward() { current?.let { hold(it); it.session?.goForward() } }

    fun reload() { current?.let { hold(it); it.session?.reload() } }

    fun back(): Boolean = when {
        fullScreen -> { exitFullScreen(); true }
        current?.canGoBack == true -> { current?.let { hold(it); it.session?.goBack() }; true }
        current?.opener != null -> { current?.let(::close); true }
        else -> false
    }

    fun exitFullScreen() { if (fullScreen) current?.session?.exitFullScreen() }

    fun toggleDesktop(tab: Tab) {
        tab.desktop = !tab.desktop
        tab.session?.let {
            it.settings.userAgentMode = if (tab.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            it.settings.viewportMode = if (tab.desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            it.reload()
        }
    }

    suspend fun suggestions(query: String) = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        store.suggest(query, now, 20) ?: Suggest.rank(query, visits, now, 20)
    }
    /** Material or glass. */
    init { app.pineapple.ui.hour = app.pineapple.ui.Hour.entries.find { it.name == prefs.getString("hour", null) } ?: app.pineapple.ui.Hour.PHONE }
    var look by mutableStateOf(app.pineapple.ui.Look.entries.find { it.name == prefs.getString("look", null) } ?: app.pineapple.ui.Look.MATERIAL)
        private set
    fun chooseHour(h: app.pineapple.ui.Hour) {
        app.pineapple.ui.hour = h; prefs.edit().putString("hour", h.name).apply()
        // From Android 12 the phone remembers it for this app, so the opening screen and pages follow too.
        if (android.os.Build.VERSION.SDK_INT >= 31) context.getSystemService(android.app.UiModeManager::class.java)?.setApplicationNightMode(when (h) { app.pineapple.ui.Hour.PHONE -> android.app.UiModeManager.MODE_NIGHT_AUTO; app.pineapple.ui.Hour.LIGHT -> android.app.UiModeManager.MODE_NIGHT_NO; app.pineapple.ui.Hour.DARK -> android.app.UiModeManager.MODE_NIGHT_YES })
        if (started) engine.shade(h); host?.recolor()
    }
    fun chooseLook(l: app.pineapple.ui.Look) { look = l; prefs.edit().putString("look", l.name).apply(); if (started) leaveRoom() }
    private fun leaveRoom() { engine.room = if (look == app.pineapple.ui.Look.MATERIAL) 0 else 56 }

    /** Down the page the glass bar steps aside, as in Safari. Going up, reaching the top or a new page brings it back. */
    var small by mutableStateOf(false)
    private var turned = 0

    var webSuggestions by mutableStateOf(prefs.getBoolean("webSuggest", true))
        private set
    fun chooseWebSuggestions(on: Boolean) { webSuggestions = on; prefs.edit().putBoolean("webSuggest", on).apply() }

    /** What the search engine suggests. Sent without cookies, and never for an address. The caller must not ask from a private tab. */
    suspend fun webSuggestions(query: String): List<String> {
        if (!webSuggestions || !started || Urls.fromInput(query, "").isNotEmpty() || Urls.shortcut(query, shortcuts) != null) return emptyList()
        val text = ask(searchEngine.suggest.replace("%s", java.net.URLEncoder.encode(query, "UTF-8"))) ?: return emptyList()
        return parseSuggestions(text).filter { !it.equals(query, true) }.distinct().take(5)
    }

    /** A small anonymous request. Null on any failure. */
    private suspend fun ask(url: String): String? = withTimeoutOrNull(4000) {
        val r = suspendCancellableCoroutine { c ->
            GeckoWebExecutor(engine.runtime).fetch(WebRequest(url), GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS).accept({ if (c.isActive) c.resume(it) }, { if (c.isActive) c.resume(null) })
        }
        withContext(Dispatchers.IO) { runCatching { r?.body?.use { b -> b.readNBytesUpTo(200_000).takeIf { r.statusCode == 200 }?.toString(Charsets.UTF_8) } }.getOrNull() }
    }

    /** A newer version than this one, once found. */
    var update by mutableStateOf<String?>(null)
        private set
    val version: String get() = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** Asks GitHub once a day. Security fixes in the engine arrive only with a new version, so this matters. */
    var looksForUpdates by mutableStateOf(prefs.getBoolean("looksForUpdates", true))
        private set
    fun chooseUpdates(on: Boolean) { looksForUpdates = on; prefs.edit().putBoolean("looksForUpdates", on).apply() }

    fun checkForUpdate(asked: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!asked && !looksForUpdates) return
        if (!asked && now - prefs.getLong("updateCheck", 0) < 24 * 60 * 60 * 1000L) return
        prefs.edit().putLong("updateCheck", now).apply()
        scope.launch {
            val tag = ask("https://api.github.com/repos/$REPO/releases/latest")?.let { runCatching { JSONObject(it).getString("tag_name") }.getOrNull() }
            when {
                tag != null && newer(tag, version) -> { update = tag; notice = "Pineapple ${tag.removePrefix("v")} is out. Get it in Settings" }
                asked -> notice = if (tag == null) "No published version found" else "You have the latest version"
            }
        }
    }
    fun openUpdate() = open("https://github.com/$REPO/releases/latest")

    // One site

    fun permissions(tab: Tab, done: (List<GeckoSession.PermissionDelegate.ContentPermission>) -> Unit) {
        if (!started) return
        engine.runtime.storageController.getPermissions(tab.info.url, tab.identity ?: tab.info.space.takeIf { spaceOf(it).ownLogins }, tab.info.private).accept({ done(it.orEmpty()) }, {})
    }

    fun permit(tab: Tab, p: GeckoSession.PermissionDelegate.ContentPermission, on: Boolean) {
        engine.runtime.storageController.setPermission(p, if (on) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
        tab.session?.reload()
    }

    // Sites that are forgotten when their last tab closes

    /** Sites that must work without scripts. */
    var scriptless by mutableStateOf(prefs.getStringSet("scriptless", null).orEmpty().toSet())
        private set
    fun chooseScripts(tab: Tab, on: Boolean) {
        val host = Urls.host(tab.info.url)
        scriptless = if (on) scriptless - host else scriptless + host
        prefs.edit().putStringSet("scriptless", scriptless).apply()
        if (tab.session?.let { allowScripts(it, tab.info.url) } == true) tab.session?.reload()
    }
    /** The engine's switch is for a whole tab, so it is set again for each site. True when it changed. */
    private fun allowScripts(session: GeckoSession, url: String): Boolean {
        val allow = !url.startsWith("http") || Urls.host(url) !in scriptless
        if (session.settings.allowJavascript == allow) return false
        session.settings.allowJavascript = allow
        return true
    }

    var fleeting by mutableStateOf(prefs.getStringSet("fleeting", null).orEmpty().toSet())
        private set
    fun chooseFleeting(host: String, on: Boolean) { fleeting = if (on) fleeting + host else fleeting - host; prefs.edit().putStringSet("fleeting", fleeting).apply() }

    /** Notes the sites to forget. The wait leaves time to undo; the note is kept so that closing the app doesn't cancel it. */
    private fun leave(hosts: List<String>) {
        // Read from the settings because this also runs while the browser is still being set up.
        val chosen = prefs.getStringSet("fleeting", null).orEmpty()
        val going = hosts.filter { it in chosen }.toSet()
        if (going.isEmpty()) return
        prefs.edit().putStringSet("leaving", prefs.getStringSet("leaving", null).orEmpty() + going).apply()
        scope.launch { delay(30_000); forgetLeft() }
    }
    private fun forgetLeft() {
        val going = prefs.getStringSet("leaving", null).orEmpty().toSet()
        if (!started || going.isEmpty()) return
        prefs.edit().remove("leaving").apply()
        (going - tabs.map { Urls.host(it.info.url) }.toSet()).filter { it in fleeting }.forEach { engine.runtime.storageController.clearDataFromBaseDomain(it, StorageController.ClearFlags.ALL) }
    }

    fun forgetSite(tab: Tab) {
        val host = Urls.host(tab.info.url)
        engine.runtime.storageController.clearDataFromBaseDomain(host, StorageController.ClearFlags.ALL).accept({ scope.launch { notice = "Data for $host deleted"; reload() } }, { scope.launch { notice = "The data could not be deleted" } })
    }

    var addons by mutableStateOf<Addons?>(null)
        private set

    private val laterFile = LaterFile(File(context.filesDir, "later.json"))
    var later by mutableStateOf<List<Later>>(emptyList())
        private set

    fun saveLater(tab: Tab) {
        val text = tab.text
        if (tab.info.private || text.isNullOrBlank()) return
        keepLater(listOf(Later(tab.info.url, tab.info.title, text)) + later.filter { it.url != tab.info.url })
        notice = "Saved to read later, offline too"
    }
    fun removeLater(l: Later) = keepLater(later - l)
    private fun keepLater(all: List<Later>) { later = all; scope.launch(writing) { laterFile.save(all) } }

    /** Without a [title], removes it. */
    fun editFavorite(space: String, f: Favorite, title: String?, url: String) {
        favorites[space] = favorites[space].orEmpty().mapNotNull { if (it != f) it else title?.let { t -> Favorite(Urls.fromInput(url, "").ifEmpty { f.url }, t.ifBlank { Urls.host(f.url) }) } }
        save()
    }
    fun firstFavorite(space: String, f: Favorite) { favorites[space] = listOf(f) + (favorites[space].orEmpty() - f); save() }

    // Translation happens on the phone. Only the language files are downloaded, once each.

    fun translate(tab: Tab) {
        val t = tab.session?.sessionTranslation ?: return
        val from = tab.language ?: return
        notice = "Translating on this phone. A new language takes a moment to download"
        tab.offered = false
        t.translate(from, tab.myLanguage, TranslationsController.SessionTranslation.TranslationOptions.Builder().downloadModel(true).build())
            .accept({ tab.translated = true }, { scope.launch { notice = "This page could not be translated" } })
    }

    fun showOriginal(tab: Tab) { tab.session?.sessionTranslation?.restoreOriginalPage()?.accept({ tab.translated = false }, {}) }

    /** Called as the search bar opens, so the first key typed already finds everything. */
    suspend fun warmSuggestions() = withContext(Dispatchers.Default) { store.warmSuggestions() }

    /** Opens a connection to where the user is probably going, or to the search engine, so the page starts sooner. */
    fun preconnect(url: String?) { if (started) runCatching { GeckoWebExecutor(engine.runtime).speculativeConnect(url ?: searchEngine.template.replace("%s", "")) } }

    fun clearBrowsingData() {
        scope.launch(Dispatchers.IO) { store.clearHistory(); shotDir.listFiles()?.forEach { it.delete() }; app.pineapple.hdr.Places.clear(context) }
        visits = emptyList()
        closed.clear()
        // Not SITE_DATA: that would sign the user out everywhere.
        engine.runtime.storageController.clearData(StorageController.ClearFlags.ALL_CACHES)
        notice = "History and cache cleared"
    }

    fun signOutEverywhere() {
        engine.runtime.storageController.clearData(StorageController.ClearFlags.SITE_DATA)
        notice = "Signed out of all sites"
        current?.session?.reload()
    }

    /** Fetches with the engine's cookies, so images behind a sign-in still work. */
    fun fetch(url: String, to: File, done: (Boolean) -> Unit) {
        val request = WebRequest.Builder(url).apply { current?.info?.url?.let(::referrer) }.build()
        GeckoWebExecutor(engine.runtime).fetch(request, cookies()).accept({ r ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { check(r!!.statusCode in 200..299); r.body!!.use { i -> to.outputStream().use { i.copyTo(it) } } }.isSuccess }
                done(ok)
            }
        }, { scope.launch { done(false) } })
    }

    /** A private page's downloads must never carry the normal sign-ins. */
    private fun cookies() = if (current?.info?.private == true) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE

    fun download(url: String) {
        if (current?.info?.private == true && privacy.tor && !tor.ready) { notice = "Waiting for Tor"; return }
        GeckoWebExecutor(engine.runtime).fetch(WebRequest.Builder(url).apply { current?.info?.url?.let(::referrer) }.build(), cookies())
            .accept({ r -> scope.launch { if (r != null) save(r) } }, { scope.launch { notice = "Download failed" } })
    }

    /** Asked once, at the first playback, when the reason for it is audible. */
    private fun askNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33 || prefs.getBoolean("asked", false)) return
        prefs.edit().putBoolean("asked", true).apply()
        host?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) {}
    }

    fun answered() { ask = asks.removeFirstOrNull() }

    // Sessions

    private fun newTab(url: String, private: Boolean, session: GeckoSession? = null, opener: String? = null): Tab {
        val tab = Tab(TabInfo(newId(), space, url, private = private, lastUsed = System.currentTimeMillis()))
        tab.opener = opener
        if (session != null) { tab.session = session; connect(tab, session) }
        tabs.add(tab)
        return tab
    }

    private fun settings(tab: Tab) = GeckoSessionSettings.Builder()
        .usePrivateMode(tab.info.private)
        .contextId(tab.identity ?: tab.info.space.takeIf { spaceOf(it).ownLogins })
        .useTrackingProtection(true)
        .suspendMediaWhenInactive(false)
        .build()

    private fun wake(tab: Tab) {
        if (tab.session != null) return
        val s = GeckoSession(settings(tab))
        tab.session = s
        connect(tab, s)
        leaveRoom()
        s.open(engine.runtime)
        // Waiting for uBlock only matters for the very first page after launch.
        engine.ready.accept({
            if (tab.session == s) allowScripts(s, tab.info.url)
            viaTor(tab) { if (tab.session == s) tab.state?.let(s::restoreState) ?: s.loadUri(tab.info.url) }
        }, {})
    }

    private fun sleep(tab: Tab, keepState: Boolean) {
        val s = tab.session ?: return
        tab.session = null
        tab.painted = false
        tab.release()
        tab.video = null
        if (!keepState) tab.state = null
        engine.detach(s)
        if (s.isOpen) s.close()
    }

    private fun sleepExcess(max: Int) = tabs.filter { it.session != null && it != current && !it.info.private && !PlaybackService.isPlaying(it.session) }.sortedByDescending { it.info.lastUsed }.drop(max - 1).forEach { sleep(it, true) }

    /** Tabs kept in memory; the rest sleep and restore where they were. More memory, more tabs. */
    private val maxLive by lazy {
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
    private var trimmed = false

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

    /** Keeps the page on screen while the next one loads, so moving between pages never flashes. */
    private fun hold(tab: Tab) {
        // The page underneath hasn't drawn yet, so the picture already up is still the right one.
        if (tab.held != null) { tab.hold(); return }
        val from = view?.takeIf { tab == current && tab.painted && tab.shown && it.session != null && it.session === tab.session } ?: return
        val done = tab.hold()
        runCatching { from.capturePixels() }.getOrNull()?.accept({ done(it) }, { done(null) })
        // Nothing may come of the load: a download, or a link inside the page.
        scope.launch { delay(400); if (!tab.started) tab.release() }
    }

    /** Refreshes the current tab's preview. The engine copies the pixels in the background. */
    /** When a page last scrolled. */
    var scrolled by androidx.compose.runtime.mutableLongStateOf(0L)
        private set

    fun capture() {
        val tab = current ?: return
        val from = view?.takeIf { it.session != null && it.session === tab.session && tab.painted && tab.shown && tab.progress == 1f } ?: return
        runCatching { from.capturePixels() }.getOrNull()?.accept({ full ->
            if (full != null) scope.launch {
                previews[tab.id] = withContext(Dispatchers.Default) {
                    val w = 540
                    val small = Bitmap.createScaledBitmap(full, w, maxOf(1, full.height * w / full.width), true)
                    small.copy(Bitmap.Config.RGB_565, false).also { small.recycle(); full.recycle() }
                }
                if (tab !in tabs) previews.remove(tab.id)
                // Kept on disk so the app opens on a picture of the page. Private tabs leave nothing behind.
                else if (!tab.info.private) previews[tab.id]?.let { p -> withContext(Dispatchers.IO) { runCatching { shot(tab.id).outputStream().use { p.compress(Bitmap.CompressFormat.JPEG, 82, it) } } } }
            }
        }, {})
    }

    var remembers by mutableStateOf(prefs.getBoolean("remember", true))
        private set
    fun rememberPages(on: Boolean) { remembers = on; prefs.edit().putBoolean("remember", on).apply() }

    private fun onText(tab: Tab, url: String, title: String, passages: List<String>) {
        tab.text = passages.joinToString("\n")
        if (tab.info.private || tab !in tabs || !remembers || !url.startsWith("http")) return
        val port = tab.port
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { runCatching { store.remember(url, title, passages, System.currentTimeMillis()) }.getOrDefault(emptyList()) }
            if (fresh.isEmpty() || port == null || tab.port != port) return@launch
            port.postMessage(JSONObject().put("type", "fresh").put("at", JSONArray(fresh)))
            tab.changes = fresh.size
        }
    }

    /** Marks what is new and moves to the next piece of it. */
    fun nextChange(tab: Tab) { tab.port?.postMessage(JSONObject().put("type", "next")) }

    suspend fun searchText(query: String, limit: Int = 20): List<Found> = withContext(Dispatchers.IO) { runCatching { store.search(query, limit) }.getOrDefault(emptyList()) }

    /** Hands the page's text to Coconut, whose assistant runs on this phone. */
    fun askCoconut(tab: Tab) {
        val text = tab.text ?: run { notice = "This page has no text to read yet"; return }
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage("app.coconut").putExtra(Intent.EXTRA_SUBJECT, tab.info.title).putExtra(Intent.EXTRA_TEXT, text.take(20_000)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { notice = "Install Coconut to ask your own offline AI" }
    }

    suspend fun findVisits(query: String): List<Visit> = withContext(Dispatchers.IO) { store.findVisits(query, 20_000) }

    /** Brings in Chrome's history, and its bookmarks as the favorites of a space of their own. */
    fun importChrome() {
        val host = host ?: return
        host.pickFiles(arrayOf("*/*"), false) { files ->
            val file = files.firstOrNull()?.path?.let(::File) ?: return@pickFiles
            notice = "Importing. A big history can take a minute"
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { ChromeData(context.cacheDir).apply { read(file); store.addVisits(visits.values) } }.also { file.parentFile?.deleteRecursively() } }
                result.onSuccess { d ->
                    if (d.bookmarks.isNotEmpty()) {
                        val into = spaces.find { it.name == "Chrome" } ?: Space(newId(), "Chrome", 4).also { spaces.add(it) }
                        favorites[into.id] = (favorites[into.id].orEmpty() + d.bookmarks.values).distinctBy { it.url }
                        save()
                    }
                    refreshVisits()
                    notice = listOfNotNull(d.visits.size.takeIf { it > 0 }?.let { "$it pages of history" }, d.bookmarks.size.takeIf { it > 0 }?.let { "$it bookmarks in the Chrome space" }).joinToString(" and ", "Imported ")
                }.onFailure { notice = (it as? java.io.IOException)?.message ?: "That file couldn't be read" }
            }
        }
    }

    fun move(restore: Boolean) {
        flush()
        context.startActivity(Intent(context, app.pineapple.MoveActivity::class.java).putExtra("restore", restore).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun forget(v: Visit) { visits = visits - v; scope.launch(Dispatchers.IO) { store.forget(v.url) } }

    fun endFind() { current?.session?.finder?.clear() }

    /** uBlock's own page for adding a list, already pointed at the one for cookie notices. */
    fun hideCookieNotices() { engine.ublock?.metaData?.baseUrl?.let { show(newTab(it + "asset-viewer.html?url=" + java.net.URLEncoder.encode(COOKIE_LIST, "UTF-8") + "&title=Cookie+notices&subscribe=1", false)) } }
    fun blockerSettings() { engine.ublock?.metaData?.optionsPageUrl?.let { show(newTab(it, false)) } }

    fun openPhoto(url: String) {
        val file = File(context.cacheDir, "photo")
        fetch(url, file) { ok ->
            if (ok) context.startActivity(HdrActivity.photo(context, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else notice = "The picture could not be loaded"
        }
    }

    /** Plays the page's video in the native HDR player, from where the page had got to. */
    fun playHdr(tab: Tab) {
        // The player and its downloads make their own connections, which Tor doesn't carry.
        if (tab.info.private && privacy.tor) { notice = "The player doesn't go through Tor. Play it in the page"; return }
        val stream = tab.video
        val id = YouTube.videoId(tab.info.url) ?: stream?.let { YouTube.videoId(it.url) }
        if (id == null && stream == null) { notice = "Start the video first, then try again"; return }
        PlaybackService.pause()
        scope.launch {
            val at = tab.port?.let { port ->
                withTimeoutOrNull(400) { suspendCancellableCoroutine { c -> tab.onTime = { t -> tab.onTime = null; if (c.isActive) c.resume(t) }; port.postMessage(JSONObject().put("type", "time")) } }
            }
            tab.onTime = null
            openVideo(VideoRequest(id, stream.takeIf { id == null }, tab.info.title, ((at ?: 0.0) * 1000).toLong(), tab.info.private, spaceOf().color))
        }
    }

    /** A page's video on its way to Downloads. [choices] is null while they are being looked up. */
    class PageSave(val title: String, val choices: List<app.pineapple.hdr.Choice>? = null, val failed: String? = null)
    var pageSave by mutableStateOf<PageSave?>(null)
        private set
    private var savingJob: kotlinx.coroutines.Job? = null

    /** Saves a page's video without opening the player. More than one quality: asks which. */
    fun savePageVideo(tab: Tab, from: Stream? = tab.video) {
        if (tab.info.private && privacy.tor) { notice = "Downloads don't go through Tor"; return }
        val id = YouTube.videoId(tab.info.url) ?: from?.let { YouTube.videoId(it.url) }
        // The page's own address stands for "nothing found".
        if (id == null && (from == null || from.url == tab.info.url && !isVideoName(from.url))) { notice = "Start the video first, then try again"; return }
        val title = tab.info.title.ifEmpty { "Video" }
        savingJob?.cancel(); exitFullScreen(); pageSave = PageSave(title)
        savingJob = scope.launch {
            runCatching { withContext(Dispatchers.IO) { (if (id != null) YouTubeClient.load(id) else Playable(title, from)).let { it to Saving.choices(it) } } }
                .onSuccess { (p, all) -> if (all.size == 1) { pageSave = null; keepVideo(p.title.ifEmpty { title }, all[0]) } else pageSave = PageSave(p.title.ifEmpty { title }, all) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; pageSave = PageSave(title, failed = (it as? java.io.IOException)?.message ?: "This video can't be downloaded") }
        }
    }
    fun keepVideo(title: String, c: app.pineapple.hdr.Choice) { pageSave = null; saveVideo(context, title, c); notice = "Downloading. ${c.label}" }
    fun stopSaving() { savingJob?.cancel(); pageSave = null }
    internal fun offerSave(s: PageSave) { pageSave = s }

    fun openVideo(url: String) {
        PlaybackService.pause()
        val page = current?.info
        openVideo(VideoRequest(null, Stream(url, Stream.Kind.FILE, headers = page?.let { mapOf("Referer" to it.url) }.orEmpty()), page?.title.orEmpty(), 0, page?.private == true, spaceOf().color))
    }

    /** Plays a video already saved on the phone. */
    fun openSaved(uri: String, name: String) { PlaybackService.pause(); openVideo(VideoRequest(null, Stream(uri, Stream.Kind.FILE), name.substringBeforeLast('.'), 0, space = spaceOf().color)) }

    /** A link straight to a video the engine can't show. One the site means to be downloaded stays a download. */
    private fun isFilm(r: WebResponse): Boolean {
        fun header(n: String) = r.headers.entries.firstOrNull { it.key.equals(n, true) }?.value.orEmpty()
        return r.uri.startsWith("http") && !header("Content-Disposition").trim().startsWith("attachment", true) && (header("Content-Type").startsWith("video/", true) || isVideoName(r.uri))
    }

    private fun openVideo(request: VideoRequest) {
        // Out of full screen first, so the page has its final size before the player closes and its surface is made again.
        exitFullScreen(); fullScreen = false
        context.startActivity(HdrActivity.video(context, request).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun connect(tab: Tab, s: GeckoSession) {
        engine.attach(s, tab, { url, title, text -> onText(tab, url, title, text) }, { stream -> savePageVideo(tab, stream) }) { icon -> loadIcon(tab.info.private, tab.info.url, icon) }
        s.promptDelegate = PagePrompts({ enqueue(it) }, { host })
        s.permissionDelegate = Permissions()
        s.mediaSessionDelegate = PlaybackService.Watcher(context, tab.info.private, ::askNotifications)
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                // The engine opens every tab on an empty page first. That is not something to show.
                tab.empty = url == "about:blank"
                tab.progress = 0.05f; tab.video = null; tab.speed = null; tab.changes = 0; tab.text = null; tab.language = null; tab.offered = false; tab.translated = false; tab.started = true
            }
            override fun onProgressChange(session: GeckoSession, progress: Int) { tab.progress = progress / 100f }
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                tab.progress = 1f
                val turn = tab.ended()
                // Some pop-ups are written into the empty page itself.
                if (tab.empty && tab.opener != null) scope.launch { delay(1500); if (tab.empty && tab.session == session) tab.painted = true }
                // A cancelled load may be making way for the next one, which starts right after.
                scope.launch { delay(400); if (!tab.started) tab.release(turn) }
                scope.launch { delay(500); if (tab == current) capture() }
            }
            override fun onSecurityChange(session: GeckoSession, info: GeckoSession.ProgressDelegate.SecurityInformation) { tab.secure = info.isSecure }
            override fun onSessionStateChange(session: GeckoSession, state: GeckoSession.SessionState) { tab.state = state; save() }
        }
        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?, perms: List<GeckoSession.PermissionDelegate.ContentPermission>, gesture: Boolean) {
                if (url == null || url == "about:blank") return
                // Moving within a page starts no load, and has nothing to wait for.
                if (tab.started) {
                    val turn = tab.commit()
                    // Very slow pages are shown as they are rather than leaving the old one up.
                    scope.launch { delay(2500); if (turn != null) tab.release(turn); if (tab.session == session) tab.painted = true }
                }
                tab.info = tab.info.copy(url = url)
                // Going back or forward doesn't ask first.
                if (allowScripts(session, url)) session.reload()
                if (!tab.info.private && tab in tabs && url.startsWith("http")) scope.launch(Dispatchers.IO) { store.visit(url, System.currentTimeMillis()) }
                save()
            }
            override fun onCanGoBack(session: GeckoSession, can: Boolean) { tab.canGoBack = can }
            override fun onCanGoForward(session: GeckoSession, can: Boolean) { tab.canGoForward = can }
            override fun onLoadRequest(session: GeckoSession, r: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny>? {
                if (!r.isRedirect && r.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT && r.uri.startsWith("http")) hold(tab)
                if (r.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT && r.uri.startsWith("http")) allowScripts(session, r.uri)
                if (Regex("^(https?|about|data|blob|javascript|moz-extension|view-source):", RegexOption.IGNORE_CASE).containsMatchIn(r.uri)) return GeckoResult.allow()
                if (r.hasUserGesture) openExternal(r.uri)
                return GeckoResult.deny()
            }
            // Sign-in pop-ups arrive here and must keep their link to the page that opened them.
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                val s2 = GeckoSession(settings(tab))
                val child = newTab(uri, tab.info.private, s2, tab.id)
                child.identity = tab.identity
                selectOnceOpen(child, s2)
                return GeckoResult.fromValue(s2)
            }
            override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String> = GeckoResult.fromValue(errorPage(uri.orEmpty(), error))
        }
        // Lets pages show which links have been opened before, with or without a tracking code. Pages themselves can't read it.
        if (!tab.info.private) s.historyDelegate = object : GeckoSession.HistoryDelegate {
            override fun onVisited(session: GeckoSession, url: String, last: String?, flags: Int): GeckoResult<Boolean> = GeckoResult.fromValue(flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL != 0)
            override fun getVisited(session: GeckoSession, urls: Array<String>): GeckoResult<BooleanArray> = GeckoResult<BooleanArray>().also { r ->
                scope.launch { r.complete(withContext(Dispatchers.IO) { runCatching { val plain = store.visited(urls); val clean = store.visited(Array(urls.size) { Urls.clean(urls[it]) }); BooleanArray(urls.size) { plain[it] || clean[it] } }.getOrDefault(BooleanArray(urls.size)) }) }
            }
        }
        s.translationsSessionDelegate = object : TranslationsController.SessionTranslation.Delegate {
            override fun onOfferTranslate(session: GeckoSession) { tab.offered = true }
            override fun onTranslationStateChange(session: GeckoSession, state: TranslationsController.SessionTranslation.TranslationState?) {
                val found = state?.detectedLanguages
                tab.language = found?.docLangTag?.takeIf { found.isDocLangTagSupported == true && it != found.userLangTag }
                found?.userLangTag?.let { tab.myLanguage = it }
                tab.translated = state?.requestedTranslationPair != null && state.error == null
            }
        }
        s.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, x: Int, y: Int) {
                scrolled = android.os.SystemClock.uptimeMillis()
                if (look == app.pineapple.ui.Look.MATERIAL || tab != current) return
                if (y <= 0) { small = false; turned = 0; return }
                // Measured from where the scrolling last changed direction, so a trembling finger changes nothing.
                if (small && y > turned || !small && y < turned) turned = y
                if (!small && y - turned > 160) { small = true; turned = y } else if (small && turned - y > 90) { small = false; turned = y }
            }
        }
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            private var naming: Job? = null
            override fun onFirstComposite(session: GeckoSession) { tab.shown = true }
            override fun onTitleChange(session: GeckoSession, title: String?) {
                tab.info = tab.info.copy(title = title.orEmpty())
                val url = tab.info.url
                // Some pages change their title every second.
                naming?.cancel()
                if (!tab.info.private && !title.isNullOrEmpty()) naming = scope.launch { delay(400); withContext(Dispatchers.IO) { store.title(url, title) }; refreshVisits() }
            }
            override fun onFirstContentfulPaint(session: GeckoSession) = tab.drawn()
            override fun onFullScreen(session: GeckoSession, on: Boolean) { if (tab == current) fullScreen = on }
            override fun onCloseRequest(session: GeckoSession) = close(tab)
            override fun onContextMenu(session: GeckoSession, x: Int, y: Int, e: GeckoSession.ContentDelegate.ContextElement) {
                val image = e.srcUri.takeIf { e.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE }
                val video = e.srcUri.takeIf { e.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO && it?.startsWith("http") == true }
                if (e.linkUri != null || image != null || video != null) menu = LinkMenu(e.linkUri, image, video)
            }
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val store = addons
                if (store != null && !tab.info.private && Addons.isAddon(response.uri, response.headers)) { response.body?.close(); scope.launch { store.installFrom(response.uri) } }
                else if (isFilm(response)) { response.body?.close(); scope.launch { menu = LinkMenu(null, null, response.uri) } }
                else scope.launch { save(response) }
            }
            override fun onCrash(session: GeckoSession) = revive(tab)
            override fun onKill(session: GeckoSession) = revive(tab)
        }
    }

    /** Android may kill a page's process. The visible tab comes straight back; others wait until opened. */
    private fun revive(tab: Tab) {
        sleep(tab, true)
        if (tab != current || !onScreen) return
        val now = SystemClock.elapsedRealtime()
        val again = tab.crashed > 0 && now - tab.crashed < 60_000
        tab.crashed = now
        if (!again) return bringBack(tab)
        // Starting it over and over would only drain the battery.
        message = "This page keeps crashing" to { if (tab == current && tab.session == null) bringBack(tab) }
    }
    private fun bringBack(tab: Tab) { wake(tab); tab.session?.let { it.setActive(true); engine.setCurrent(it, true) } }
    private var onScreen = true

    private fun enqueue(a: Ask) { if (ask == null) ask = a else asks.add(a) }

    private inner class Permissions : GeckoSession.PermissionDelegate {
        override fun onAndroidPermissionsRequest(s: GeckoSession, permissions: Array<String>?, callback: GeckoSession.PermissionDelegate.Callback) {
            val h = host
            if (h == null || permissions == null) callback.reject() else h.requestPermissions(permissions) { if (it) callback.grant() else callback.reject() }
        }

        override fun onContentPermissionRequest(s: GeckoSession, p: GeckoSession.PermissionDelegate.ContentPermission): GeckoResult<Int> {
            val allow = GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
            val deny = GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
            val site = Urls.host(p.uri)
            val question = when (p.permission) {
                // Muted autoplay is how sites show animations; protected playback is how Netflix and Spotify work.
                GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE, GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS,
                GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> return GeckoResult.fromValue(allow)
                GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "$site wants to know your location"
                GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "${Urls.host(p.thirdPartyOrigin.orEmpty())} wants to use your sign-in on $site"
                GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS, GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> "$site wants to connect to devices on your network"
                else -> return GeckoResult.fromValue(deny)
            }
            val r = GeckoResult<Int>()
            enqueue(Ask.Message(question, "", "Allow", "Don't allow", { r.complete(allow) }, { r.complete(deny) }, { r.complete(deny) }))
            return r
        }

        override fun onMediaPermissionRequest(s: GeckoSession, uri: String, video: Array<GeckoSession.PermissionDelegate.MediaSource>?, audio: Array<GeckoSession.PermissionDelegate.MediaSource>?, callback: GeckoSession.PermissionDelegate.MediaCallback) {
            val wants = listOfNotNull("camera".takeIf { !video.isNullOrEmpty() }, "microphone".takeIf { !audio.isNullOrEmpty() })
            val needed = listOfNotNull(Manifest.permission.CAMERA.takeIf { !video.isNullOrEmpty() }, Manifest.permission.RECORD_AUDIO.takeIf { !audio.isNullOrEmpty() }).toTypedArray()
            enqueue(Ask.Message("${Urls.host(uri)} wants to use your ${wants.joinToString(" and ")}", "", "Allow", "Don't allow", {
                host?.requestPermissions(needed) { ok -> if (ok) callback.grant(video?.firstOrNull(), audio?.firstOrNull()) else callback.reject() } ?: callback.reject()
            }, callback::reject, callback::reject))
        }
    }

    /** Links meant for other apps. `intent:` links are stripped so a page cannot target private app screens. */
    private fun openExternal(uri: String) {
        val intent = runCatching {
            if (uri.startsWith("intent:")) Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply { component = null; selector = null; addCategory(Intent.CATEGORY_BROWSABLE) }
            else Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        }.getOrNull() ?: return
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        val fallback = intent.getStringExtra("browser_fallback_url")?.takeIf { it.startsWith("https://") }
        enqueue(Ask.Message("Open another app?", uri.take(120), "Open", "Cancel", {
            runCatching { context.startActivity(intent) }.onFailure { if (fallback != null) navigate(fallback) else notice = "No app can open this link" }
        }, {}, {}))
    }

    private fun save(r: WebResponse) {
        val type = r.headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value?.substringBefore(';')?.trim() ?: "application/octet-stream"
        fun header(n: String) = r.headers.entries.firstOrNull { it.key.equals(n, true) }?.value
        val name = URLUtil.guessFileName(r.uri, header("Content-Disposition"), type)
        val size = header("Content-Length")?.toLongOrNull()?.takeIf { header("Content-Encoding") == null } ?: -1
        val body = r.body ?: run { notice = "$name could not be downloaded"; return }
        notice = "Downloading $name"
        askNotifications()
        Transfers.start(context, Transfer(name) { t ->
            t.onCancel = { body.close() }
            r.setReadTimeoutMillis(60_000)
            Transfers.save(context, name, type) { uri ->
                body.use { i -> context.contentResolver.openOutputStream(uri)!!.use { o ->
                    val buffer = ByteArray(1 shl 16); var done = 0L
                    while (true) { val n = i.read(buffer); if (n < 0) break; o.write(buffer, 0, n); done += n; t.step(if (size > 0) (done.toFloat() / size).coerceAtMost(1f) else -1f) }
                    if (size > 0 && done < size) throw java.io.IOException("The connection dropped before the end")
                } }
            }
        })
    }

    private fun loadIcon(private: Boolean, page: String, icon: String) {
        val host = Urls.host(page)
        if (private || host.isEmpty() || host in icons) return
        val cache = iconDir.resolve(host)
        scope.launch {
            val hit = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(cache.path) }
            if (hit != null) icons[host] = hit else fetch(icon, cache) { ok ->
                scope.launch { withContext(Dispatchers.IO) { if (ok) BitmapFactory.decodeFile(cache.path) else null }?.let { icons[host] = it } }
            }
        }
    }

    private fun refreshVisits() {
        scope.launch {
            val (all, best) = withContext(Dispatchers.IO) { store.visits().let { it to Suggest.rank("", it, System.currentTimeMillis()) } }
            visits = all; top = best
        }
    }

    /** Batches bursts of changes into one write. */
    private fun save() {
        saving?.cancel()
        saving = scope.launch { delay(800); flush() }
    }

    /** One write at a time and in order, or an older list could bring closed tabs back. */
    private val writing = Dispatchers.IO.limitedParallelism(1)

    fun flush() {
        val keep = tabs.filter { !it.info.private }
        val infos = keep.map { it.info }
        val states = keep.mapNotNull { t -> t.written()?.let { t.id to it } }
        val now = Saved(spaces.toList(), infos, favorites.toMap(), space, current?.takeIf { !it.info.private }?.id, emptyMap())
        // Turning page states into text is the slow part, so it stays off the main thread.
        scope.launch(writing) { store.save(Saved(now.spaces, now.tabs, now.favorites, now.space, now.current, states.associate { (id, text) -> id to text() })) }
    }

    private fun errorPage(uri: String, e: WebRequestError): String {
        val (title, text) = if (e.code == WebRequestError.ERROR_HTTPS_ONLY) "This site has no secure version" to "Private tabs open only secure (HTTPS) pages, and so do all tabs when that is on in Settings, under Privacy." else when (e.category) {
            WebRequestError.ERROR_CATEGORY_SECURITY -> "This connection is not safe" to "The site's certificate is not valid, so someone could be reading what you send. Pineapple did not open it."
            WebRequestError.ERROR_CATEGORY_NETWORK -> "Can't reach this site" to "Check your connection, then try again."
            WebRequestError.ERROR_CATEGORY_URI -> "Can't find this site" to "Check the address for typing mistakes."
            WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "This site is dangerous" to "It has been reported for stealing information or installing harmful software."
            else -> "This page didn't load" to "Try again in a moment."
        }
        val html = """<!doctype html><meta name=viewport content="width=device-width"><meta name=color-scheme content="light dark"><style>body{font:17px/1.5 system-ui;margin:0;min-height:90vh;display:flex;flex-direction:column;justify-content:center;padding:32px}h1{font-size:28px;line-height:1.2;margin:0 0 8px}p{margin:0;opacity:.7}</style><h1>$title</h1><p>$text</p><p style="margin-top:16px">${android.text.TextUtils.htmlEncode(Urls.host(uri))}</p>""" +
            if (uri.startsWith("http")) """<a href="${android.text.TextUtils.htmlEncode(uri)}" style="align-self:start;margin-top:24px;padding:14px 24px;border-radius:28px;background:#ffc93c;color:#2b2100;font-weight:600;text-decoration:none">Try again</a>""" else ""
        return "data:text/html;charset=utf-8;base64," + Base64.encodeToString(html.toByteArray(), Base64.NO_WRAP)
    }

    private companion object {
        /** Half the memory of a normal bitmap, and no difference to see at this size. */
        val SMALL = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val STARTERS = listOf(Favorite("https://m.youtube.com", "YouTube"), Favorite("https://mail.google.com", "Gmail"), Favorite("https://github.com", "GitHub"), Favorite("https://en.wikipedia.org", "Wikipedia"))
        fun newId() = UUID.randomUUID().toString().take(8)
    }
}

/** [suggest] answers with JSON: the query, then a list of searches. */
enum class SearchEngine(val label: String, val template: String, val suggest: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s", "https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s", "https://duckduckgo.com/ac/?type=list&q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s", "https://search.brave.com/api/suggest?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s", "https://api.bing.com/osjson.aspx?query=%s"),
}

private fun parseShortcuts(json: String): List<Shortcut>? = runCatching { JSONArray(json).let { a -> (0 until a.length()).map(a::getJSONObject).map { Shortcut(it.getString("word"), it.getString("name"), it.getString("to")) } } }.getOrNull()

private const val REPO = "fuzailmansuri/browser_pineapple"

internal fun parseSuggestions(json: String): List<String> = runCatching { JSONArray(json).getJSONArray(1).let { a -> (0 until a.length()).map(a::getString) } }.getOrDefault(emptyList())

/** Compares version numbers part by part, so 0.10 is newer than 0.9. */
internal fun newer(tag: String, than: String): Boolean {
    fun parts(v: String) = Regex("\\d+").findAll(v).map { it.value.toIntOrNull() ?: 0 }.toList()
    val a = parts(tag); val b = parts(than)
    for (i in 0 until maxOf(a.size, b.size)) { val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
    return false
}

private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) { val n = read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
    return out.toByteArray()
}

/** uBlock Origin ships this list but leaves it off. The address is the one in its own catalogue, so it is switched on instead of added twice. */
private const val COOKIE_LIST = "https://ublockorigin.github.io/uAssets/thirdparties/easylist-cookies.txt"

enum class PrivateDns(val label: String, val address: String?) {
    PHONE("Same as phone", null),
    CLOUDFLARE("Cloudflare", "https://cloudflare-dns.com/dns-query"),
    QUAD9("Quad9", "https://dns.quad9.net/dns-query"),
    MULLVAD("Mullvad", "https://dns.mullvad.net/dns-query"),
}
