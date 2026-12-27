package app.pineapple.ui

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.browser.Browser
import app.pineapple.browser.Tab
import app.pineapple.core.Urls
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** The page's words and nothing else. Can read them aloud with the phone's own voice. */
@Composable
fun ReaderPage(browser: Browser, url: String, title: String, text: String, onOpen: (() -> Unit)? = null, onClose: () -> Unit) = Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
    val words = remember(text) { text.split('\n').filter(String::isNotBlank) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var voice by remember { mutableStateOf<TextToSpeech?>(null) }
    // The paragraph being read, or -1.
    var at by remember { mutableIntStateOf(-1) }
    DisposableEffect(Unit) { onDispose { voice?.shutdown() } }
    LaunchedEffect(at) { if (at >= 0) list.animateScrollToItem(at + 1, -200) }
    fun read(engine: TextToSpeech) {
        val from = (list.firstVisibleItemIndex - 1).coerceAtLeast(0)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) { scope.launch { at = id.toInt() } }
            override fun onDone(id: String) { if (id.toInt() == words.lastIndex) scope.launch { at = -1 } }
            @Deprecated("Deprecated in Java") override fun onError(id: String) { scope.launch { at = -1 } }
        })
        at = from
        for (i in from..words.lastIndex) engine.speak(words[i].take(TextToSpeech.getMaxSpeechInputLength()), if (i == from) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "$i")
    }
    fun toggle() {
        val now = voice
        if (at >= 0) { now?.stop(); at = -1 } else if (now != null) read(now)
        else voice = TextToSpeech(context) { status -> scope.launch { if (status == TextToSpeech.SUCCESS) voice?.let(::read) else { voice = null; browser.notice = "This phone has no voice installed" } } }
    }
    Column(Modifier.safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Urls.host(url), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onOpen != null) androidx.compose.material3.TextButton(onOpen) { Text("Open page") }
            IconButton(::toggle) { Icon(if (at >= 0) Glyphs.Pause else Glyphs.Volume, if (at >= 0) "Stop reading" else "Read aloud") }
            IconButton(onClose) { Icon(Glyphs.Close, "Close reader") }
        }
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(20.dp, 8.dp, 20.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { Text(title, Modifier.semantics { heading() }.padding(bottom = 8.dp), fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold) }
                itemsIndexed(words) { i, w ->
                    Text(w, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (i == at) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent).padding(if (i == at) 10.dp else 0.dp), fontSize = (18 * browser.textSize).sp, lineHeight = (28 * browser.textSize).sp)
                }
            }
        }
    }
}

/** What one site may do and has stored. */
@Composable
fun SitePage(browser: Browser, tab: Tab, onClose: () -> Unit) = Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
    val all = remember { mutableStateListOf<ContentPermission>() }
    // The engine's answers are fixed copies, so the switches keep their own state.
    val on = remember { mutableStateListOf<Boolean>() }
    LaunchedEffect(Unit) { browser.permissions(tab) { found -> all.clear(); on.clear(); found.filter { name(it.permission) != null && it.value != ContentPermission.VALUE_PROMPT }.forEach { all.add(it); on.add(it.value == ContentPermission.VALUE_ALLOW) } } }
    Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Urls.host(tab.info.url), Modifier.weight(1f).semantics { heading() }, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            IconButton(onClose) { Icon(Glyphs.Close, "Close site settings") }
        }
        Group("Allowed or blocked", if (all.isEmpty()) "This site hasn't asked for anything yet. It always asks before using your camera or microphone." else "It always asks before using your camera or microphone.") {
            all.forEachIndexed { i, p -> Line(name(p.permission)!!, trailing = { Switch(on[i], { on[i] = it; browser.permit(tab, p, it) }) }) }
        }
        val host = Urls.host(tab.info.url)
        if (!tab.info.private) Group {
            Line("JavaScript", if (host in browser.scriptless) "Off. Many pages won't work." else "Turn off to stop pop-ups and make pages lighter", leading = Symbol(Icons.Default.Settings), trailing = { Switch(host !in browser.scriptless, { browser.chooseScripts(tab, it) }) })
            Line("Forget on close", "Signs you out and deletes its data half a minute after its last tab closes", leading = Symbol(Glyphs.Close), trailing = { Switch(host in browser.fleeting, { browser.chooseFleeting(host, it) }) })
        }
        if (!tab.info.private && browser.spaces.size > 1) Group("Links from other apps", "Where links to $host open when another app sends them.") {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                app.pineapple.hdr.Chips("Open in", listOf(null) + browser.spaces.map { it.id }, browser.homes[host]?.takeIf { id -> browser.spaces.any { it.id == id } }, { id -> browser.spaces.find { it.id == id }?.name ?: "Current space" }) { browser.chooseHome(host, it) }
            }
        }
        Group { Line("Delete this site's data", "Signs you out of it", { browser.forgetSite(tab); onClose() }, Symbol(Icons.Default.Delete)) }
    }
}

private fun name(permission: Int) = when (permission) {
    PermissionDelegate.PERMISSION_GEOLOCATION -> "Location"
    PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> "Play sound by itself"
    PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> "Play silent video by itself"
    PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "Keep data for offline use"
    PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "Play protected video"
    PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "Use your sign-in on other sites"
    PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS, PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> "Connect to devices on your network"
    else -> null
}
