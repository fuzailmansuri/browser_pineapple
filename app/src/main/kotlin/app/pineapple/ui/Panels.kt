package app.pineapple.ui

import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ButtonGroup
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageMenu(browser: Browser, tab: Tab, onClose: () -> Unit, onFind: () -> Unit, onHistory: () -> Unit, onSettings: () -> Unit) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), containerColor = MaterialTheme.colorScheme.surface) {
    PageMenuContent(browser, tab, onClose, onFind, onHistory, onSettings)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PageMenuContent(browser: Browser, tab: Tab, onClose: () -> Unit, onFind: () -> Unit, onHistory: () -> Unit, onSettings: () -> Unit) = Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
    val starred = browser.isFavorite(tab)
    ButtonGroup({}, Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action("Forward", Icons.AutoMirrored.Default.ArrowForward, tab.canGoForward) { tab.session?.goForward(); onClose() }
        if (tab.progress < 1f) Action("Stop", Icons.Default.Close) { tab.session?.stop(); onClose() } else Action("Reload", Icons.Default.Refresh) { tab.session?.reload(); onClose() }
        Action(if (starred) "Starred" else "Favorite", Icons.Default.Star, on = starred) { browser.toggleFavorite(tab) }
        Action("Share", Icons.Default.Share) { onClose(); browser.host?.share(tab.info.url) }
    }
    Group {
        Line("Ad blocker", if (tab.blocked.isEmpty()) "Nothing blocked on this page yet" else "${tab.blocked} blocked on this page", { onClose(); browser.engine.showPanel() })
        Line("Ask Coconut about this page", "Your own AI, offline on this phone", { onClose(); browser.askCoconut(tab) })
        Line("Play video in HDR", if (tab.video == null && app.pineapple.core.HdrSite.forUrl(tab.info.url) == null) "Start a video on this page first" else "Real HDR when the site has it, HDR Boost when it doesn't", { onClose(); browser.playHdr(tab) })
        Line("Find in page", onClick = onFind)
        Line("Desktop site", trailing = { Switch(tab.desktop, { browser.toggleDesktop(tab) }) })
        Line("Pin tab", "Other tabs close after a day unused", trailing = { Switch(tab.info.pinned, { browser.togglePin(tab) }) })
    }
    Group {
        Line("History", onClick = onHistory)
        Line("Settings", onClick = onSettings)
        Line("Close tab", onClick = { onClose(); browser.dismiss(listOf(tab)) })
    }
}

/** The pressed button widens and squares off while its neighbours give way. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun ButtonGroupScope.Action(label: String, icon: ImageVector, enabled: Boolean = true, on: Boolean = false, onClick: () -> Unit) = customItem({
    val source = remember { MutableInteractionSource() }
    val scheme = MaterialTheme.colorScheme
    Surface(onClick, Modifier.weight(1f).animateWidth(source), enabled, morph(source, 32.dp, 16.dp, on), if (on) scheme.primary else scheme.surfaceContainerLow, interactionSource = source) {
        Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            val color = (if (on) scheme.onPrimary else scheme.onSurface).copy(alpha = if (enabled) 1f else 0.35f)
            Icon(icon, null, tint = color)
            Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
        }
    }
}) {}

@Composable
fun SettingsPage(browser: Browser, becomeDefault: () -> Unit, onHistory: () -> Unit, onClose: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Surface(Modifier.appear().fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                IconButton(onClose) { Icon(Icons.Default.Close, "Close settings") }
            }
            Group { Line("Make Pineapple the default browser", "Links from other apps will open here", becomeDefault, Symbol(Icons.Default.Home)) }
            if (hasWallpaperColors) Group("Color", "Every space has its own color. Change it with the pencil in the tab overview.") {
                val space = browser.spaceOf()
                Line("Wallpaper colors", "Material You, for the ${space.name} space", leading = Symbol(Icons.Default.Favorite), trailing = { Switch(space.color == WALLPAPER, { browser.editSpace(space.id, space.name, if (it) WALLPAPER else 0) }) })
            }
            Group("Search engine") {
                SearchEngine.entries.forEach { e ->
                    Line(e.label, onClick = { browser.chooseSearch(e) }, on = browser.searchEngine == e) { if (browser.searchEngine == e) Icon(Icons.Default.Check, "Selected", tint = MaterialTheme.colorScheme.primary) }
                }
            }
            Group("Ad blocking", "uBlock Origin blocks ads and trackers on every site, including YouTube.") { Line("Filter lists and rules", onClick = { onClose(); browser.blockerSettings() }, leading = Symbol(Icons.Default.Lock)) }
            Group("Privacy", "Clearing history keeps you signed in to your sites.") {
                Line("History", onClick = onHistory, leading = Symbol(Icons.Default.DateRange))
                Line("Remember what pages say", "Search by content and see what changed. Stays on this phone; skips private tabs and pages with password or card fields.", leading = Symbol(Icons.Default.Search), trailing = { Switch(browser.remembers, browser::rememberPages) })
                Line("Clear history and cache", onClick = browser::clearBrowsingData, leading = Symbol(Icons.Default.Delete))
                Line("Sign out of all sites", onClick = { sure = true }, leading = Symbol(Icons.AutoMirrored.Default.ExitToApp))
            }
            Group("HDR", "The HDR player opens a page's video outside the page. The label in its corner says HDR for real HDR video, or HDR Boost for ordinary video with raised highlights. Copy-protected video, as on Netflix, only plays in its own page or app.") {
                Line("Photos", "Real HDR photos, or HDR Boost for normal ones", leading = Symbol(Icons.Default.Star))
                Line("Videos", "Tap the HDR button beside the address once a video is playing", leading = Symbol(Icons.Default.PlayArrow))
            }
            Group("About") { Line("Pineapple 0.5.1", "Built on Mozilla GeckoView (MPL 2.0) and uBlock Origin (GPL 3.0)", leading = Symbol(Icons.Default.Info)) }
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
    val days = remember(browser.visits, query) {
        browser.visits.filter { query.isBlank() || it.title.contains(query, true) || it.url.contains(query, true) }
            .groupBy { java.time.Instant.ofEpochMilli(it.last).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.toList()
    }
    Surface(Modifier.appear().fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("History", Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                IconButton(onClose) { Icon(Icons.Default.Close, "Close history") }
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
                            IconButton({ browser.forget(v) }) { Icon(Icons.Default.Close, "Remove from history", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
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
    browser.ask?.let { ask -> androidx.compose.runtime.key(ask) { AskDialog(ask, browser::answered) } }
    browser.menu?.let { m ->
        val close = { browser.menu = null }
        ModalBottomSheet(close, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                (m.link ?: m.image ?: m.video)?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
                m.link?.let { link ->
                    Group {
                        Line("Open in background", onClick = { close(); browser.open(link, browser.current?.info?.private == true, background = true) })
                        Line("Open in private tab", onClick = { close(); browser.open(link, true) })
                        Line("Share link", onClick = { close(); browser.host?.share(link) })
                    }
                }
                m.image?.let { image ->
                    Group {
                        Line("View in HDR", onClick = { close(); browser.openPhoto(image) })
                        Line("Save image", onClick = { close(); browser.download(image) })
                    }
                }
                m.video?.let { video ->
                    Group {
                        Line("Play in HDR player", onClick = { close(); browser.openVideo(video) })
                        Line("Save video", onClick = { close(); browser.download(video) })
                    }
                }
            }
        }
    }
    if (browser.started) browser.engine.panel?.let { panel ->
        ModalBottomSheet(browser.engine::closePanel, sheetState = rememberModalBottomSheetState(true)) {
            AndroidView({ GeckoView(it).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW); setSession(panel) } }, Modifier.fillMaxWidth().height(460.dp), onRelease = { it.releaseSession() })
        }
    }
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
                        if (c.id in picked) Icon(Icons.Default.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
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
