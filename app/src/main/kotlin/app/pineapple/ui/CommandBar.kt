package app.pineapple.ui

import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.Animatable
import app.pineapple.browser.*
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.pineapple.browser.Browser
import app.pineapple.core.Answers
import app.pineapple.core.Urls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One field for searching, addresses and jumping to open tabs. Results stack up from the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandBar(browser: Browser, newTab: Boolean, warm: Boolean = false, speak: Boolean = false, onLeave: () -> Unit = {}, onClose: () -> Unit) {
    val pilot = browser.pilot
    val here = if (newTab) "" else browser.current?.info?.url.orEmpty()
    var text by remember { mutableStateOf(TextFieldValue(here, TextRange(0, here.length))) }
    val secret = browser.privacy.here || browser.current?.info?.private == true
    var private by remember { mutableStateOf(secret) }
    val focus = remember { FocusRequester() }
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    // Each question to the clipboard is a round trip to another process, so ask once and don't wait for it.
    var hasClip by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { hasClip = withContext(Dispatchers.IO) { clipboard.hasPrimaryClip() } }
    LaunchedEffect(Unit) { if (!warm) { if (!speak) focus.requestFocus(); if (!secret) browser.preconnect(null) } }
    LaunchedEffect(Unit) { browser.warmSuggestions() }
    fun go(input: String) { if (input.isBlank()) return; onClose(); if (newTab) browser.open(input, private, from = browser.current) else browser.navigate(input) }

    val query = if (text.text == here) "" else text.text.trim()
    val open = remember(query) { if (query.isEmpty()) emptyList() else browser.tabs.filter { it != browser.current && !it.info.private && (it.info.title.contains(query, true) || Urls.host(it.info.url).contains(query, true)) }.take(2) }
    // Ranked off the main thread; typing never waits for it.
    var ranked by remember { mutableStateOf(if (warm) browser.top else emptyList()) }
    LaunchedEffect(query) { ranked = if (query.isEmpty()) (if (warm) browser.top else emptyList()) else browser.suggestions(query).also { if (!private && !secret) browser.preconnect(it.firstOrNull()?.url) } }
    val visits = remember(ranked, open) { ranked.filter { v -> open.none { it.info.url == v.url } }}

    var web by remember { mutableStateOf(emptyList<String>()) }
    // The old answers stay until new ones come, so the list doesn't jump.
    LaunchedEffect(query) { if (query.length < 2 || secret || private) web = emptyList() else { kotlinx.coroutines.delay(90); web = browser.webSuggestions(query) } }
    // Speaking takes the place of the list: only the words and Hex's wave. The search starts by itself.
    var speaking by remember { mutableStateOf(false) }
    fun talk() { speaking = true; pilot.dictate { speaking = false; go(it) } }
    if (!warm) {
        LaunchedEffect(Unit) { if (speak) talk() }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (speaking) pilot.deafen() } }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { if (speaking) { pilot.deafen(); speaking = false } }
    }
    val hears = if (speaking) pilot.hears else app.pineapple.pilot.Pilot.Hears.NOTHING
    val listening = hears != app.pineapple.pilot.Pilot.Hears.NOTHING
    var found by remember { mutableStateOf(emptyList<app.pineapple.browser.Found>()) }
    LaunchedEffect(query) { found = if (query.length < 4) emptyList() else { kotlinx.coroutines.delay(120); browser.searchText(query, 12) } }
    val said = found.filter { f -> visits.none { it.url == f.url } && open.none { it.info.url == f.url } }.take(4)
    val answer = remember(query) { Answers.of(query) }
    val shortcut = remember(query, browser.shortcuts) { Urls.shortcut(query, browser.shortcuts) }
    val list = rememberLazyListState()
    // New letters bring the best match back into view.
    LaunchedEffect(query, ranked) { list.scrollToItem(0) }

    // Laid out once for where the keyboard will end up, then carried there with it. Following it with layout would measure every result again on every frame.
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val bars = WindowInsets.navigationBars
    val ride = if (LocalGlass.current != null) Modifier.offset { val floor = bars.getBottom(this); IntOffset(0, maxOf(target.getBottom(this), floor) - maxOf(ime.getBottom(this), floor)) }
        else Modifier.graphicsLayer { val floor = bars.getBottom(this); translationY = (maxOf(target.getBottom(this), floor) - maxOf(ime.getBottom(this), floor)).toFloat() }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = if (LocalGlass.current == null) 0.45f else 0.2f)).clickable(null, null, onClick = onClose).statusBarsPadding().navigationBarsPadding().windowInsetsPadding(target).padding(10.dp), Alignment.BottomCenter) {
        // Pulled down, the panel goes with the finger and closes. The list of results takes its own drags first.
        val drop = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val close by rememberUpdatedState(onClose)
        val pull = if (!browser.switches.pullToClose.on) Modifier else Modifier.pointerInput(Unit) {
            val speed = VelocityTracker()
            detectVerticalDragGestures(
                onDragStart = { speed.resetTracking() },
                onDragEnd = { if (drop.value > 90.dp.toPx() || drop.value > 0 && speed.calculateVelocity().y > 900f) close() else scope.launch { drop.animateTo(0f) } },
                onDragCancel = { scope.launch { drop.animateTo(0f) } },
            ) { c, dy -> speed.addPosition(c.uptimeMillis, c.position); c.consume(); scope.launch { drop.snapTo((drop.value + dy).coerceAtLeast(0f)) } }
        }
        Pane(ride.appear().then(pull).offset { IntOffset(0, drop.value.roundToInt()) }.fillMaxWidth().clickable(null, null) {}, 28f) {
            Column(Modifier.padding(vertical = 8.dp)) {
                if (listening) Text(pilot.saying.ifEmpty { "Listening" }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleLarge, color = if (pilot.saying.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                else if (speaking) pilot.unheard?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                // Best match first, right above the field and the thumb. Scroll up for the rest.
                // Nothing typed yet: favorites, in one row. History comes with the first letter.
                val favorites = browser.favorites[browser.space].orEmpty()
                if (!listening && query.isEmpty() && favorites.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    items(favorites) { f -> FavoriteTile(browser, browser.space, f, Modifier.width(84.dp)) { go(f.url) } }
                }
                if (!listening) LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 256.dp).fillMaxWidth(), list, reverseLayout = true) {
                    if (answer != null) item("answer") { Line(answer, "Tap to copy", { onClose(); browser.copy(answer, "Answer") }, { Icon(Glyphs.Equals, null, Modifier.padding(2.dp), tint = MaterialTheme.colorScheme.primary) }) }
                    shortcut?.let { (to, words) -> item("shortcut") { Line(words, "Search ${to.name}", { go(query) }, { Icon(Glyphs.Search, null, Modifier.padding(2.dp), tint = MaterialTheme.colorScheme.primary) }) } }
                    items(open, { "tab " + it.id }) { t -> Line(t.info.title.ifEmpty { Urls.host(t.info.url) }, "Switch to tab", { onClose(); onLeave(); browser.select(t) }, { SiteIcon(t.info.url, browser.icons) }) }
                    items(web, { "web $it" }) { w -> Line(w, null, { go(w) }, { Icon(Glyphs.Search, null, Modifier.padding(2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }) }
                    items(visits, { "page " + it.url }) { v -> Line(v.title.ifEmpty { Urls.host(v.url) }, Urls.host(v.url), { go(v.url) }, { SiteIcon(v.url, browser.icons) }) }
                    items(said, { "text " + it.url }) { f -> Line(f.title.ifEmpty { Urls.host(f.url) }, f.snippet, { go(f.url) }, { SiteIcon(f.url, browser.icons) }) }
                }
                if (!listening) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                    if (!secret && !private && query.isNotEmpty()) AssistChip({ onClose(); onLeave(); browser.pilot.wanted = query }, { Text("Ask Pilot") })
                    if (hasClip) AssistChip({ clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.let { go(it.toString()) } }, { Text("Paste and go") })
                    if (newTab) FilterChip(private, { private = !private }, { Text("Private tab") }) else if (query.isEmpty()) {
                        AssistChip({ clipboard.setPrimaryClip(ClipData.newPlainText("Address", here)); onClose(); if (Build.VERSION.SDK_INT < 33) browser.notice = "Address copied" }, { Text("Copy address") })
                        AssistChip({ onClose(); browser.host?.share(here) }, { Text("Share") })
                        AssistChip({ onClose(); browser.reload() }, { Text("Reload") })
                    }
                }
                if (listening) VoiceStrip({ pilot.level }, { pilot.beat }, hears == app.pineapple.pilot.Pilot.Hears.WRITING, { pilot.deafen(); speaking = false; focus.requestFocus() }, pilot::heard, Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 4.dp))
                else Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Glyphs.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f)) {
                        if (text.text.isEmpty()) Text("Search or ask", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // A tab about to be private asks the keyboard not to learn, as private tabs do.
                        Untaught(private && !secret) {
                            BasicTextField(
                                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search or enter address" }, singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Uri, ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { go(text.text) }),
                            )
                        }
                    }
                    // Speech may go to a speech service, so it is not offered in private.
                    if (text.text.isEmpty() && !secret && !private) IconButton(::talk) { Icon(Glyphs.Mic, "Search by voice") }
                    if (text.text.isNotEmpty()) IconButton({ text = TextFieldValue("") }) { Icon(Glyphs.Close, "Clear") }
                }
            }
        }
    }
}

@Composable
fun FindBar(browser: Browser, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(0 to 0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun find(back: Boolean = false) = if (text.isEmpty()) { browser.endFind(); at = 0 to 0 } else browser.find(text, back) { a, b -> at = a to b }
    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Pane(Modifier.weight(1f).height(44.dp), 22f, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Text("Find in page", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BasicTextField(text, { text = it; find() }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Find in page" }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { find() }))
                }
                if (text.isNotEmpty()) Text(if (at.second == 0) "None" else "${at.first} of ${at.second}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton({ find(true) }) { Icon(Glyphs.Up, "Previous") }
        IconButton({ find() }) { Icon(Glyphs.Down, "Next") }
        IconButton(onClose) { Icon(Glyphs.Close, "Close") }
    }
}
