package app.pineapple.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.browser.Addons
import app.pineapple.browser.Browser
import app.pineapple.browser.Later
import app.pineapple.core.Favorite
import app.pineapple.core.Shortcut
import app.pineapple.core.Urls

@Composable
private fun Sheet(title: String, onClose: () -> Unit, content: @Composable () -> Unit) = Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
            IconButton(onClose) { Icon(Glyphs.Close, "Close ${title.lowercase()}") }
        }
        content()
    }
}

@Composable
fun AddonsPage(browser: Browser, onClose: () -> Unit) = Sheet("Add-ons", onClose) {
    val addons = browser.addons
    val mine = addons?.installed.orEmpty()
    if (mine.isNotEmpty()) Group("Yours") {
        mine.forEach { e ->
            Line(e.metaData.name ?: e.id, "Version ${e.metaData.version}", { onClose(); addons?.show(e) }, Symbol(Glyphs.Puzzle)) {
                Switch(e.metaData.enabled, { addons?.turn(e, it) })
                IconButton({ addons?.remove(e) }) { Icon(Icons.Default.Delete, "Remove ${e.metaData.name}") }
            }
        }
    }
    val offered = Addons.SUGGESTED.filter { s -> mine.none { it.metaData.name.orEmpty().startsWith(s.name, true) } }
    if (offered.isNotEmpty()) Group("Open source picks") {
        offered.forEach { s -> Line(s.name, if (addons?.busy == s.slug) "Downloading" else "${s.detail}. ${s.license}", { addons?.install(s.slug) }, Symbol(Glyphs.Puzzle)) { Icon(Glyphs.Plus, "Add ${s.name}") } }
    }
    Group(footer = "These are Firefox add-ons, checked and signed by Mozilla. They don't run in private tabs. Some made for computers won't work on a phone.") {
        Line("Find more", "On an add-on's page, choose Add to Pineapple in the menu. Signed .xpi files from GitHub work too", { onClose(); browser.open("https://addons.mozilla.org/android/") }, Symbol(Glyphs.Search))
    }
}

@Composable
fun LaterPage(browser: Browser, onClose: () -> Unit) {
    var reading by remember { mutableStateOf<Later?>(null) }
    Sheet("Read later", onClose) {
        if (browser.later.isEmpty()) Text("Save a page from its menu and its words stay here, even without a connection.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Group { browser.later.forEach { l -> Line(l.title.ifEmpty { Urls.host(l.url) }, Urls.host(l.url), { reading = l }, { SiteIcon(l.url, browser.icons) }) { IconButton({ browser.removeLater(l) }) { Icon(Icons.Default.Delete, "Remove ${l.title}") } } } }
    }
    reading?.let { l ->
        androidx.activity.compose.BackHandler { reading = null }
        ReaderPage(browser, l.url, l.title, l.text, onOpen = { onClose(); browser.open(l.url) }) { reading = null }
    }
}

/** Adds a search shortcut, or changes [old]. */
@Composable
fun ShortcutDialog(browser: Browser, old: Shortcut?, onDone: () -> Unit) {
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var word by remember { mutableStateOf(old?.word.orEmpty()) }
    var to by remember { mutableStateOf(old?.template ?: "https://") }
    var tried by remember { mutableStateOf(false) }
    val problem = Shortcut.problem(word, to)
    AlertDialog(onDone, { TextButton({ if (problem == null) { browser.changeShortcut(old, Shortcut(word.trim(), name.trim().ifEmpty { Urls.host(to) }, to.trim())); onDone() } else tried = true }) { Text("Save") } },
        title = { Text(if (old == null) "Add a shortcut" else "Edit shortcut") },
        dismissButton = { if (old != null) TextButton({ browser.changeShortcut(old, null); onDone() }) { Text("Remove", color = MaterialTheme.colorScheme.error) } else TextButton(onDone) { Text("Cancel") } },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(word, { word = it }, label = { Text("Shortcut") }, placeholder = { Text("!w") }, singleLine = true)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            OutlinedTextField(to, { to = it }, label = { Text("Address with %s for the words") }, singleLine = true, isError = tried && problem != null, supportingText = if (tried && problem != null) ({ Text(problem) }) else null)
        } })
}

@Composable
fun FavoriteDialog(browser: Browser, space: String, f: Favorite, onDone: () -> Unit) {
    var name by remember { mutableStateOf(f.title) }
    var url by remember { mutableStateOf(f.url) }
    AlertDialog(onDone, { TextButton({ browser.editFavorite(space, f, name, url); onDone() }) { Text("Save") } }, title = { Text("Edit favorite") },
        dismissButton = { TextButton({ browser.editFavorite(space, f, null, url); onDone() }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            OutlinedTextField(url, { url = it }, label = { Text("Address") }, singleLine = true)
            TextButton({ browser.firstFavorite(space, f); onDone() }) { Text("Move to front") }
        } })
}
