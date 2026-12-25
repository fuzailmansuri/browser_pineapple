package app.pineapple.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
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
import app.pineapple.core.Urls

/** One field for searching, addresses and jumping to open tabs. Results stack up from the keyboard. */
@Composable
fun CommandBar(browser: Browser, newTab: Boolean, warm: Boolean = false, onClose: () -> Unit) {
    val here = if (newTab) "" else browser.current?.info?.url.orEmpty()
    var text by remember { mutableStateOf(TextFieldValue(here, TextRange(0, here.length))) }
    var private by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    // Each question to the clipboard is a round trip to another process, so ask once.
    val hasClip = remember { clipboard.hasPrimaryClip() }
    LaunchedEffect(Unit) { if (!warm) { focus.requestFocus(); browser.preconnect(null) } }
    LaunchedEffect(Unit) { browser.warmSuggestions() }
    fun go(input: String) { if (input.isBlank()) return; onClose(); if (newTab) browser.open(input, private) else browser.navigate(input) }

    val query = if (text.text == here) "" else text.text.trim()
    val open = remember(query) { if (query.isEmpty()) emptyList() else browser.tabs.filter { it != browser.current && (it.info.title.contains(query, true) || Urls.host(it.info.url).contains(query, true)) }.take(2) }
    // Ranked off the main thread; typing never waits for it.
    var ranked by remember { mutableStateOf(browser.top) }
    LaunchedEffect(query) { ranked = if (query.isEmpty()) browser.top else browser.suggestions(query).also { if (!private) browser.preconnect(it.firstOrNull()?.url) } }
    val visits = remember(ranked, open) { ranked.filter { v -> open.none { it.info.url == v.url } }}

    var found by remember { mutableStateOf(emptyList<app.pineapple.browser.Found>()) }
    LaunchedEffect(query) { found = if (query.length < 4) emptyList() else { kotlinx.coroutines.delay(120); browser.searchText(query, 12) } }
    val said = found.filter { f -> visits.none { it.url == f.url } && open.none { it.info.url == f.url } }.take(4)
    val list = rememberLazyListState()
    // New letters bring the best match back into view.
    LaunchedEffect(query, ranked) { list.scrollToItem(0) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)).clickable(null, null, onClick = onClose).statusBarsPadding().navigationBarsPadding().imePadding().padding(10.dp), Alignment.BottomCenter) {
        Surface(Modifier.appear().fillMaxWidth().clickable(null, null) {}, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(vertical = 8.dp)) {
                // Best match first, right above the field and the thumb. Scroll up for the rest.
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(), list, reverseLayout = true) {
                    items(open, { "tab " + it.id }) { t -> Line(t.info.title.ifEmpty { Urls.host(t.info.url) }, "Switch to tab", { onClose(); browser.select(t) }, { SiteIcon(t.info.url, browser.icons) }) }
                    items(visits, { "page " + it.url }) { v -> Line(v.title.ifEmpty { Urls.host(v.url) }, Urls.host(v.url), { go(v.url) }, { SiteIcon(v.url, browser.icons) }) }
                    items(said, { "text " + it.url }) { f -> Line(f.title.ifEmpty { Urls.host(f.url) }, f.snippet, { go(f.url) }, { SiteIcon(f.url, browser.icons) }) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                    if (hasClip) AssistChip({ clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.let { go(it.toString()) } }, { Text("Paste and go") })
                    if (newTab) FilterChip(private, { private = !private }, { Text("Private tab") }) else {
                        AssistChip({ clipboard.setPrimaryClip(ClipData.newPlainText("Address", here)); onClose(); if (Build.VERSION.SDK_INT < 33) browser.notice = "Address copied" }, { Text("Copy address") })
                        AssistChip({ onClose(); browser.host?.share(here) }, { Text("Share") })
                        AssistChip({ onClose(); browser.current?.session?.reload() }, { Text("Reload") })
                    }
                }
                Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f)) {
                        if (text.text.isEmpty()) Text("Search or enter address", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        BasicTextField(
                            text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search or enter address" }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Uri, ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { go(text.text) }),
                        )
                    }
                    if (text.text.isNotEmpty()) IconButton({ text = TextFieldValue("") }) { Icon(Icons.Default.Close, "Clear") }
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
        Surface(Modifier.weight(1f).height(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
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
        IconButton({ find(true) }) { Icon(Icons.Default.KeyboardArrowUp, "Previous") }
        IconButton({ find() }) { Icon(Icons.Default.KeyboardArrowDown, "Next") }
        IconButton(onClose) { Icon(Icons.Default.Close, "Close") }
    }
}
