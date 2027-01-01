package app.pineapple.ui

import app.pineapple.browser.*
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import app.pineapple.core.Urls
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ButtonGroup
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pineapple.browser.Ask
import app.pineapple.browser.Browser
import app.pineapple.browser.SearchEngine
import app.pineapple.browser.Tab
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt.Type
import org.mozilla.geckoview.GeckoView
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.IsoFields

/** What the menu can lead to. */
class MenuActions(val close: () -> Unit, val find: () -> Unit, val history: () -> Unit, val downloads: () -> Unit, val settings: () -> Unit, val reader: () -> Unit = {}, val site: () -> Unit = {}, val later: () -> Unit = {}, val addons: () -> Unit = {}, val oldTabs: () -> Unit = {})

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageMenu(browser: Browser, tab: Tab?, go: MenuActions, open: Boolean = true) {
    val scroll = rememberScrollState()
    LaunchedEffect(open) { if (!open) scroll.scrollTo(0) }
    Drawer(go.close, open, 0.8f) { PageMenuContent(browser, tab, go, scroll) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PageMenuContent(browser: Browser, tab: Tab?, go: MenuActions, scroll: androidx.compose.foundation.ScrollState = rememberScrollState()) = Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).verticalScroll(scroll), Arrangement.spacedBy(8.dp)) {
    if (tab != null) {
        val starred = browser.isFavorite(tab)
        val loading by remember(tab) { derivedStateOf { tab.progress < 1f } }
        ButtonGroup({}, Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("Forward", Glyphs.Forward, tab.canGoForward) { browser.forward(); go.close() }
            if (loading) Action("Stop", Glyphs.Close) { tab.session?.stop(); go.close() } else Action("Reload", Glyphs.Reload) { browser.reload(); go.close() }
            Action(if (starred) "Starred" else "Favorite", Glyphs.Star, on = starred) { browser.toggleFavorite(tab) }
            Action("Share", Glyphs.Share) { go.close(); browser.host?.share(tab.info.url) }
        }
    }
    val busy = app.pineapple.Transfers.running.firstOrNull()
    ButtonGroup({}, Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(busy?.share?.takeIf { it >= 0 }?.let { "${(it * 100).toInt()}%" } ?: "Downloads", Glyphs.Download, on = busy != null, onClick = go.downloads)
        Action("History", Glyphs.Calendar, onClick = go.history)
        if (tab != null) Action("Find", Glyphs.Search, onClick = go.find)
        Action("Settings", Glyphs.Settings, onClick = go.settings)
    }
    Reopen(browser, go.close)
    Group {
        if (tab?.info?.private != true) Line("Pilot", if (browser.pilot.ready) "Tell it what to do here, or anywhere on the web" else "An assistant that works pages for you", { go.close(); browser.pilot.wanted = "" }, Symbol(Glyphs.Pilot))
        if (browser.later.isNotEmpty()) Line("Read later", "${browser.later.size} saved", go.later, Symbol(Glyphs.Bookmark))
        if (browser.archived.isNotEmpty()) Line("Old tabs", "${browser.archived.size} closed for being unused", go.oldTabs, Symbol(Glyphs.Tabs))
        Line("Add-ons", "Dark mode for every site, password managers and more", go.addons, Symbol(Glyphs.Puzzle))
        Line("New private tab", "Locks, burns, and never remembers", { go.close(); browser.startPrivate() }, Symbol(Glyphs.Hidden))
        if (tab?.info?.private == true) {
            Line("Burn private tabs", "All of them, with everything they stored", { go.close(); browser.burn() }, Symbol(Glyphs.Fire))
            Line("Keep this page", "Moves it to a normal tab", { go.close(); browser.keep(tab) }, Symbol(Glyphs.Star))
        } else if (tab != null) Line("Make this page private", "Moves it and takes it out of your history", { go.close(); browser.makePrivate(tab) }, Symbol(Glyphs.Hidden))
    }
    if (tab != null) {
        Spacer(Modifier.height(4.dp))
        Group {
            if (tab.video != null || app.pineapple.core.HdrSite.forUrl(tab.info.url) != null) {
                Line("Play in the player", "In HDR when the site has it", { go.close(); browser.playHdr(tab) }, Symbol(Glyphs.Play))
                Line("Download video", "Straight from the page, in the quality you choose", { go.close(); browser.savePageVideo(tab) }, Symbol(Glyphs.Download))
            }
            app.pineapple.browser.Addons.slug(tab.info.url)?.let { slug -> Line("Add to Pineapple", "Installs this add-on", { go.close(); browser.addons?.install(slug) }, Symbol(Glyphs.Puzzle)) }
            Line("Add to Home screen", "Opens this site like an app", onClick = { go.close(); browser.pinToHome(tab) }, leading = Symbol(Glyphs.Home))
            Line("Pin tab", if (browser.switches.closeOld.on) "Other tabs close after a day unused" else "Stays at the top", leading = Symbol(Glyphs.Pin), trailing = { Switch(tab.info.pinned, { browser.togglePin(tab) }) })
            Line("Desktop site", leading = Symbol(Glyphs.Desktop), trailing = { Switch(tab.desktop, { browser.toggleDesktop(tab) }) })
            if (!tab.text.isNullOrBlank() && !tab.info.private) Line("Save for later", "Keeps the words, for reading offline", { go.close(); browser.saveLater(tab) }, Symbol(Glyphs.Bookmark))
            if (!tab.text.isNullOrBlank()) Line("Reader", "Just the words. Can read them aloud", go.reader, Symbol(Glyphs.Book))
            if (tab.translated) Line("Show original", "Undo the translation", { go.close(); browser.showOriginal(tab) }, Symbol(Glyphs.Language))
            else tab.language?.let { l -> Line("Translate from ${java.util.Locale.forLanguageTag(l).displayLanguage}", "Done on this phone. The page is not sent anywhere", { go.close(); browser.translate(tab) }, Symbol(Glyphs.Language)) }
            Line("Site settings", "Permissions and stored data", go.site, Symbol(Glyphs.Sliders))
            Line("Ad blocker", if (tab.blocked.isEmpty()) "Nothing blocked on this page yet" else "${tab.blocked} blocked on this page", { go.close(); browser.engine.showPanel() }, Symbol(Glyphs.Shield))
            Line("Ask Coconut about this page", "Your own AI, offline on this phone", { go.close(); browser.askCoconut(tab) }, Symbol(Glyphs.Terminal))
            Line("Page speed", (tab.speed ?: "Not measured yet") + ". Tap for a full test", { go.close(); browser.open("https://browserbench.org/Speedometer3.1/") }, Symbol(Glyphs.Info))
            Line("Save as a picture", "The whole page, to Downloads", { go.close(); browser.savePicture(tab) }, Symbol(Glyphs.Picture))
            Line("Save as PDF", "Goes to Downloads", { go.close(); browser.savePdf(tab) }, Symbol(Glyphs.File))
            Line("Print", onClick = { go.close(); tab.session?.printPageContent() }, leading = Symbol(Glyphs.File))
            Line("Close tab", onClick = { go.close(); browser.dismiss(listOf(tab)) }, leading = Symbol(Glyphs.Close))
        }
    }
}

/** Longer than the few seconds Undo lasts. */
@Composable
private fun Reopen(browser: Browser, onClose: () -> Unit) {
    val last = browser.closed.lastOrNull()?.first ?: return
    Group { Line("Reopen closed tab", last.title.ifEmpty { Urls.host(last.url) }, { onClose(); browser.reopen() }, Symbol(Glyphs.Reload)) }
}

/** The pressed button widens and squares off while its neighbours give way. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun ButtonGroupScope.Action(label: String, icon: ImageVector, enabled: Boolean = true, on: Boolean = false, onClick: () -> Unit) = customItem({
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Surface(onClick, Modifier.weight(1f).animateWidth(source), enabled, morph(source, 18.dp, 12.dp, on), if (on) scheme.primary else scheme.surfaceContainerHigh, interactionSource = source) {
        Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            val color = (if (on) scheme.onPrimary else scheme.onSurface).copy(alpha = if (enabled) 1f else 0.35f)
            Icon(icon, null, tint = color)
            Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
        }
    }
}) {}

@Composable
fun SettingsPage(browser: Browser, becomeDefault: () -> Unit, onHistory: () -> Unit, onAddons: () -> Unit = {}, onOldTabs: () -> Unit = {}, onClose: () -> Unit) {
    var credits by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<app.pineapple.core.Shortcut?>(null) }
    var adding by remember { mutableStateOf(false) }
    var listing by remember { mutableStateOf(false) }
    if (adding || editing != null) ShortcutDialog(browser, editing) { adding = false; editing = null }
    Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
                IconButton(onClose) { Icon(Glyphs.Close, "Close settings") }
            }
            Group { Line("Make Pineapple the default browser", "Links from other apps will open here", becomeDefault, Symbol(Glyphs.Home)) }
            val space = browser.spaceOf()
            Group("Theme", "Every space has its own color. This one is for ${space.name}.") {
                Segment { Column(Modifier.fillMaxWidth().padding(16.dp)) { app.pineapple.hdr.Chips("Light or dark", Hour.entries, hour, { it.label }, browser::chooseHour) } }
                Segment {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(4.dp)) {
                        Text("Color: ${colorName(space.color)}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                        FlowRow { COLOR_CHOICES.forEach { i ->
                            Box(Modifier.size(48.dp).clip(CircleShape).selectable(space.color == i, role = Role.RadioButton) { browser.editSpace(space.id, space.name, i) }.semantics { contentDescription = colorName(i) }, Alignment.Center) { Dot(swatch(i), space.color == i, MaterialTheme.colorScheme.onSurface) }
                        } }
                    }
                }
            }
            Group("Look", "Glass bends the page behind it, which takes a little more battery. If the phone can't keep up, it makes itself simpler." + if (android.os.Build.VERSION.SDK_INT < 33) " This phone can blur or tint it, but bending light needs Android 13." else "") {
                Look.entries.forEach { l -> Line(l.label, when (l) { Look.MATERIAL -> "Solid and calm. The fastest"; Look.CLEAR -> "Shows the most of the page"; Look.TINTED -> "Easier to read over busy pages" }, { browser.chooseLook(l) }, on = browser.look == l) { if (browser.look == l) Icon(Glyphs.Check, "Selected", tint = MaterialTheme.colorScheme.primary) } }
            }
            FeelRows()
            BehaviourSettings(browser, onOldTabs)
            Group("Search engine") {
                SearchEngine.entries.forEach { e ->
                    Line(e.label, onClick = { browser.chooseSearch(e) }, on = browser.searchEngine == e) { if (browser.searchEngine == e) Icon(Glyphs.Check, "Selected", tint = MaterialTheme.colorScheme.primary) }
                }
            }
            Group("Search shortcuts", "Type the shortcut, a space, then what you're looking for: !w pineapple") {
                Line("Search one site directly", browser.shortcuts.joinToString(", ") { it.word }.ifEmpty { "None yet" }, { listing = !listing }, Symbol(Glyphs.Search)) { Icon(if (listing) Glyphs.Up else Glyphs.Down, if (listing) "Hide" else "Show", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (listing) {
                    browser.shortcuts.forEach { s -> Line(s.name, s.word, { editing = s }) }
                    Line("Add a shortcut", "For any site with a search page", { adding = true })
                }
            }
            Group("Add-ons") { Line("Firefox add-ons", "Dark Reader, Bitwarden and more", onAddons, Symbol(Glyphs.Puzzle)) }
            Group("Pilot", "Works pages for you with ChatGPT, Claude, Gemini or your own model. It only ever reaches this browser, never the rest of your phone, and not private tabs.") { Line("Pilot", browser.pilot.maker?.let { "${it.label}, ${browser.pilot.model}" } ?: "Not connected", { onClose(); browser.pilot.wanted = "" }, Symbol(Glyphs.Pilot)) }
            Group("Search suggestions") { Line("Suggest searches as I type", "Sends what you type to ${browser.searchEngine.label}, without cookies. Never in private tabs.", leading = Symbol(Glyphs.Search), trailing = { Switch(browser.webSuggestions, browser::chooseWebSuggestions) }) }
            Group("Pages") { Column(Modifier.fillMaxWidth().padding(16.dp)) { app.pineapple.hdr.Chips("Text size", listOf(0.85f, 1f, 1.2f, 1.5f), browser.textSize, { "${(it * 100).roundToInt()}%" }, browser::chooseTextSize) } }
            Group("Ad blocking", "uBlock Origin blocks ads and trackers on every site, including YouTube.") {
                Line("Filter lists and rules", onClick = { onClose(); browser.blockerSettings() }, leading = Symbol(Glyphs.Lock))
                Line("Hide cookie notices", "Opens the list for it. Tap Subscribe once.", { onClose(); browser.hideCookieNotices() }, Symbol(Glyphs.Close))
            }
            Group("Private tabs", "Every private tab is separate from the others. They never appear in history, screenshots or the recent apps view.") { PrivateSettings(browser) }
            Group("Privacy", "Clearing history keeps you signed in to your sites.") {
                Line("History", onClick = onHistory, leading = Symbol(Glyphs.Calendar))
                Line("Remember what pages say", "Search by content and see what changed. Stays on this phone; skips private tabs and pages with password or card fields.", leading = Symbol(Glyphs.Search), trailing = { Switch(browser.remembers, browser::rememberPages) })
                Line("Secure pages only", "Refuses pages that aren't encrypted", leading = Symbol(Glyphs.Lock), trailing = { Switch(browser.httpsOnly, browser::chooseHttpsOnly) })
                Line("Clear history and cache", onClick = browser::clearBrowsingData, leading = Symbol(Glyphs.Trash))
                Line("Sign out of all sites", onClick = { sure = true }, leading = Symbol(Glyphs.Exit))
            }
            Group("Private DNS", if (browser.dns.address == null) "Site addresses are looked up the way the rest of your phone does it." else "${browser.dns.label} looks up site addresses over an encrypted connection. If it can't be reached, your phone's way is used.") {
                Column(Modifier.fillMaxWidth().padding(16.dp)) { app.pineapple.hdr.Chips("Look up addresses with", app.pineapple.browser.PrivateDns.entries, browser.dns, { it.label }, browser::chooseDns) }
            }
            Group("Your data", "Android doesn't let one browser read another's data, so it comes through a file from Google. On Google's page tap Next step, then Create export, and wait for its email. Download the zip from there, then come back and open it. Passwords are never in it.") {
                Line("1. Export from Google", "Opens Takeout with only Chrome chosen", { onClose(); browser.open("https://takeout.google.com/settings/takeout/custom/chrome") }, Symbol(Glyphs.Home))
                Line("2. Open the zip here", "A bookmarks page or a computer's History file works too", { onClose(); browser.importChrome() }, Symbol(Glyphs.Import))
                Line("Back up everything", "One locked file, saved where you choose", { browser.move(false) }, Symbol(app.pineapple.ui.Glyphs.Download))
                Line("Restore a backup", "Move to a new phone with your sign-ins", { browser.move(true) }, Symbol(Glyphs.Reload))
            }
            Group("Video and photos", "The HDR player opens a page's video outside the page. The label in its corner says HDR only for real HDR video. Everything else plays exactly as the site made it. Copy-protected video, as on Netflix, only plays in its own page or app.") {
                Line("Download button on videos", "On the site's own player, in the corner, when its video can be saved", leading = Symbol(Glyphs.Download), trailing = { Switch(browser.saveButton, browser::chooseSaveButton) })
                app.pineapple.TurnWideLine()
                Line("Photos", "HDR photos open in HDR, normal ones as they are", leading = Symbol(Glyphs.Sun))
                Line("Videos", "Tap Play or HDR beside the address once a video is playing", leading = Symbol(Glyphs.Play))
            }
            Group("About") {
                Line("Pineapple 0.17.1", "Built on Mozilla GeckoView (MPL 2.0) and uBlock Origin (GPL 3.0)", leading = Symbol(Glyphs.Info))
                Line("Credits", "Everyone whose work is in here", { credits = !credits }, Symbol(Glyphs.Heart))
                val new = browser.update
                Line(if (new != null) "Get ${new.removePrefix("v")}" else "Check for updates", if (browser.looksForUpdates) "Looks on GitHub once a day" else "Only when you tap here", { if (new != null) { onClose(); browser.openUpdate() } else browser.checkForUpdate(true) }, Symbol(Glyphs.Reload), new != null) { Switch(browser.looksForUpdates, browser::chooseUpdates) }
            }
            if (credits) Credits { onClose(); browser.open(it) }
        }
    }
    if (sure) AlertDialog({ sure = false }, { TextButton({ sure = false; browser.signOutEverywhere() }) { Text("Sign out") } }, dismissButton = { TextButton({ sure = false }) { Text("Cancel") } }, title = { Text("Sign out of all sites?") }, text = { Text("This deletes cookies and site data in every space.") })
}

@Composable
fun HistoryPage(browser: Browser, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val today = LocalDate.now()
    var found by remember { mutableStateOf(emptyList<app.pineapple.browser.Found>()) }
    LaunchedEffect(query) { kotlinx.coroutines.delay(120); found = browser.searchText(query) }
    var listed by remember { mutableStateOf(browser.visits) }
    LaunchedEffect(browser.visits, query) { kotlinx.coroutines.delay(80); listed = browser.findVisits(query) }
    val days = remember(listed) {
        listed.groupBy { java.time.Instant.ofEpochMilli(it.last).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.toList()
    }
    Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("History", Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
                IconButton(onClose) { Icon(Glyphs.Close, "Close history") }
            }
            LazyColumn(Modifier.weight(1f)) {
                if (days.isEmpty() && found.isEmpty()) item { Text(if (query.isBlank()) "Pages you visit will appear here." else "Nothing matches.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (found.isNotEmpty()) item("found") { Header("Pages that say this", Modifier.padding(top = 16.dp, bottom = 4.dp)) }
                items(found, { "text " + it.url }) { f -> Line(f.title.ifEmpty { app.pineapple.core.Urls.host(f.url) }, f.snippet, { onClose(); browser.open(f.url) }, { SiteIcon(f.url, browser.icons) }) }
                days.forEach { (day, visits) ->
                    item(day.toString()) { Header(when (day) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)) }, Modifier.padding(top = 16.dp, bottom = 4.dp)) }
                    items(visits, { it.url }) { v ->
                        Row(Modifier.animateItem().fillMaxWidth().clickable { onClose(); browser.open(v.url) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            SiteIcon(v.url, browser.icons)
                            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                Text(v.title.ifEmpty { v.url }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(app.pineapple.core.Urls.host(v.url), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            IconButton({ listed = listed - v; browser.forget(v) }) { Icon(Glyphs.Close, "Remove from history", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 12.dp), placeholder = { Text("Search titles and what pages said") }, singleLine = true, shape = androidx.compose.foundation.shape.CircleShape)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Dialogs(browser: Browser) {
    browser.pageSave?.let { s ->
        ModalBottomSheet(browser::stopSaving, containerColor = MaterialTheme.colorScheme.surface, sheetState = rememberModalBottomSheetState(true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), Arrangement.spacedBy(16.dp)) {
                Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
                    Text("Download video", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    Text(s.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                if (s.failed != null) Text(s.failed, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
                else if (s.choices == null) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp).semantics { contentDescription = "Looking up qualities" })
                else Group(footer = "Saved to Downloads, in the original quality. Keep to videos you have the right to save.") { s.choices.forEach { c -> Line(c.label, onClick = { browser.keepVideo(s.title, c) }, leading = Symbol(Glyphs.Download)) } }
            }
        }
    }
    browser.ask?.let { ask -> androidx.compose.runtime.key(ask) { AskDialog(ask, browser::answered) } }
    browser.menu?.let { m ->
        val close = { browser.menu = null }
        ModalBottomSheet(close, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                (m.link ?: m.image ?: m.video)?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
                m.link?.let { link ->
                    Group {
                        Line("Preview", "A look without leaving this page", { close(); browser.peek(link) })
                        Line("Open in background", onClick = { close(); browser.open(link, browser.current?.info?.private == true, background = true, from = browser.current) })
                        Line("Open in private tab", onClick = { close(); browser.open(link, true) })
                        Line("Copy link", if (Urls.clean(link) != link) "Without its tracking code" else null, { close(); browser.copy(Urls.clean(link), "Link") })
                        Line("Share link", onClick = { close(); browser.host?.share(Urls.clean(link)) })
                    }
                }
                m.image?.let { image ->
                    Group {
                        app.pineapple.hdr.PhotoLine(browser, image, close)
                        Line("Save image", onClick = { close(); browser.download(image) })
                    }
                }
                m.video?.let { video ->
                    Group {
                        Line("Play in the player", onClick = { close(); browser.openVideo(video) })
                        Line("Save video", onClick = { close(); browser.download(video) })
                    }
                }
            }
        }
    }
    browser.peeking?.let { tab -> androidx.compose.runtime.key(tab.id) { Peek(browser, tab) } }
    if (browser.started) browser.engine.panel?.let { panel ->
        ModalBottomSheet(browser.engine::closePanel, sheetState = rememberModalBottomSheetState(true)) {
            AndroidView({ GeckoView(it).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW); setSession(panel) } }, Modifier.fillMaxWidth().height(460.dp), onRelease = { it.releaseSession() })
        }
    }
}

/** Another page in a sheet, with its real address always in view. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Peek(browser: Browser, tab: Tab) = ModalBottomSheet({ browser.endPeek(false) }, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surface) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SiteIcon(tab.info.url, browser.icons)
        Column(Modifier.weight(1f)) {
            Text(Urls.host(tab.info.url), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (tab.info.title.isNotEmpty()) Text(tab.info.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Button({ browser.endPeek(true) }) { Text("Open") }
    }
    AndroidView({ GeckoView(it).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW); tab.session?.let(::setSession) } }, Modifier.fillMaxWidth().fillMaxHeight(0.82f), onRelease = { it.releaseSession(); browser.peeked(tab) })
}

@Composable
private fun AskDialog(ask: Ask, done: () -> Unit) {
    fun answer(block: () -> Unit) { done(); block() }
    when (ask) {
        is Ask.Message -> AlertDialog({ answer(ask.cancel) }, { TextButton({ answer(ask.confirm) }) { Text(ask.ok) } },
            dismissButton = ask.no?.let { { TextButton({ answer(ask.reject) }) { Text(it) } } }, title = ask.title.takeIf { it.isNotEmpty() }?.let { { Text(it) } }, text = ask.text.takeIf { it.isNotEmpty() }?.let { { Text(it, Modifier.verticalScroll(rememberScrollState())) } })
        is Ask.Input -> {
            var v by remember { mutableStateOf(ask.value) }
            AlertDialog({ answer(ask.cancel) }, { TextButton({ answer { ask.confirm(v) } }) { Text("OK") } }, dismissButton = { TextButton({ answer(ask.cancel) }) { Text("Cancel") } },
                title = ask.title.takeIf { it.isNotEmpty() }?.let { { Text(it) } }, text = { OutlinedTextField(v, { v = it }, label = { Text(ask.text) }) })
        }
        is Ask.Login -> {
            var user by remember { mutableStateOf(ask.user) }
            var password by remember { mutableStateOf("") }
            AlertDialog({ answer(ask.cancel) }, { TextButton({ answer { ask.confirm(user, password) } }) { Text("Sign in") } }, dismissButton = { TextButton({ answer(ask.cancel) }) { Text("Cancel") } },
                title = { Text("Sign in") }, text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(ask.text)
                        if (!ask.passwordOnly) OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true)
                        OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    }
                })
        }
        is Ask.Choices -> {
            val picked = remember { mutableStateListOf<String>().apply { addAll(ask.items.filter { it.selected }.map { it.id }) } }
            AlertDialog({ answer(ask.cancel) }, { if (ask.multiple) TextButton({ answer { ask.confirm(picked.toList()) } }) { Text("Done") } }, title = ask.text.takeIf { it.isNotEmpty() }?.let { { Text(it) } }, text = {
                LazyColumn { items(ask.items) { c ->
                    if (c.header) Header(c.label, Modifier.padding(top = 12.dp, bottom = 4.dp)) else Row(
                        Modifier.fillMaxWidth().clickable(c.enabled) { if (ask.multiple) { if (!picked.remove(c.id)) picked.add(c.id) } else answer { ask.confirm(listOf(c.id)) } }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (c.enabled) 1f else 0.4f))
                        if (c.id in picked) Icon(Glyphs.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                    }
                } }
            })
        }
        is Ask.DateTime -> {
            val context = LocalContext.current
            DisposableEffect(ask) {
                var answered = false
                fun finish(block: () -> Unit) { if (!answered) { answered = true; answer(block) } }
                val dialog = pickDate(context, ask, { v -> finish { ask.confirm(v) } }, { finish(ask.cancel) })
                dialog.show()
                onDispose { answered = true; dialog.dismiss() }
            }
        }
    }
}

/** Android's own pickers, answering in the text formats HTML form fields use. */
private fun pickDate(context: android.content.Context, ask: Ask.DateTime, ok: (String) -> Unit, cancel: () -> Unit): android.app.Dialog {
    val time = runCatching { LocalTime.parse(ask.value.substringAfter('T')) }.getOrDefault(LocalTime.now())
    fun clock(done: (String) -> Unit) = TimePickerDialog(context, { _, h, m -> done("%02d:%02d".format(h, m)) }, time.hour, time.minute, android.text.format.DateFormat.is24HourFormat(context)).apply { setOnCancelListener { cancel() } }
    if (ask.type == Type.TIME) return clock(ok)
    val date = runCatching { LocalDate.parse(ask.value.substringBefore('T').let { if (it.length == 7) "$it-01" else it }) }.getOrDefault(LocalDate.now())
    return DatePickerDialog(context, { _, y, m, d ->
        val day = LocalDate.of(y, m + 1, d)
        when (ask.type) {
            Type.MONTH -> ok(day.toString().take(7))
            Type.WEEK -> ok("%04d-W%02d".format(day.get(IsoFields.WEEK_BASED_YEAR), day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)))
            Type.DATETIME_LOCAL -> clock { ok("${day}T$it") }.show()
            else -> ok(day.toString())
        }
    }, date.year, date.monthValue - 1, date.dayOfMonth).apply { setOnCancelListener { cancel() } }
}
