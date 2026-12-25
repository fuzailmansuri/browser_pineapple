package app.pineapple.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.browser.Browser

@Composable
fun PrivateStart(browser: Browser, onType: () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
    // The address field never scrolls out of reach, however long the rest gets.
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp), Arrangement.spacedBy(16.dp, Alignment.Bottom)) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Private", Modifier.weight(1f).semantics { heading() }, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        IconButton({ browser.home() }) { Icon(Icons.Default.Close, "Leave private") }
    }
    val open = browser.privateTabs()
    if (open.isNotEmpty()) Group("Open") {
        open.forEach { t -> Line("Private tab", app.pineapple.core.Urls.host(t.info.url), { browser.select(t) }, Symbol(Glyphs.Hidden)) { IconButton({ browser.dismiss(listOf(t)) }) { Icon(Icons.Default.Close, "Close tab") } } }
        Line("Burn all", "Closes them and erases what they stored", { browser.burn() }, Symbol(Glyphs.Fire))
    }
    Group("How it works", (if (browser.privacy.tor) "Tor hides where you are from sites, and the sites from your network. It is slower, some sites refuse it, and signing in still tells a site who you are. For your safety to depend on it, use Tor Browser." else "Your network and the sites you visit can still see your connection.") + " Files you download stay.") {
        Line("Every tab is separate", "Each has its own cookies, so signing in on one tells the others nothing", leading = Symbol(Glyphs.Hidden))
        PrivateSettings(browser)
    }
    }
    Surface(onType, Modifier.fillMaxWidth().padding(bottom = 14.dp).height(60.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Search or enter address privately", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shared by the private start page and Settings. */
@Composable
fun PrivateSettings(browser: Browser) {
    val rules = browser.privacy
    val tor = browser.tor
    Line("Tor", when { !rules.tor -> "Hides your address by passing pages through three volunteers around the world. Free"; tor.ready -> "Connected. Every tab takes its own path"; tor.stuck -> "Stuck at ${tor.progress} %. This network may be blocking Tor"; tor.progress != null -> "Connecting, ${tor.progress} %"; else -> "Connects when you open a private page" }, leading = Symbol(Glyphs.Onion), trailing = { Switch(rules.tor, browser::chooseTor) })
    Line("Lock when I leave", "Opens with your fingerprint, face or PIN", leading = Symbol(Icons.Default.Lock), trailing = { Switch(rules.locks, rules::chooseLocks) })
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).fillMaxWidth().padding(16.dp)) {
        app.pineapple.hdr.Chips("Burn after I've been away for", listOf(0, 1, 10, 60), rules.burnAfter, { when (it) { 0 -> "Never"; 60 -> "1 hour"; else -> "$it min" } }, rules::chooseBurnAfter)
    }
}

/** Covers everything while private tabs are locked. */
@Composable
fun Locked(browser: Browser) = Surface(Modifier.fillMaxSize().clickable(null, null) {}, color = MaterialTheme.colorScheme.background) {
    fun unlock() { browser.host?.unlock { if (it) browser.privacy.locked = false } }
    LaunchedEffect(Unit) { unlock() }
    Column(Modifier.safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(Glyphs.Hidden, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Private tabs are locked", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Button(::unlock, Modifier.padding(top = 12.dp)) { Text("Unlock") }
        TextButton({ browser.home() }) { Text("Leave private") }
        TextButton({ browser.burn() }) { Text("Burn them", color = MaterialTheme.colorScheme.error) }
    }
}

/** A sheet of flame that sweeps up the screen once per burn. */
@Composable
fun Flames(browser: Browser) {
    val at = remember { Animatable(1f) }
    val burns = browser.privacy.burns
    val first = remember { burns }
    LaunchedEffect(burns) { if (burns != first) { at.snapTo(0f); at.animateTo(1f, tween(420)) } }
    if (at.value < 1f) Canvas(Modifier.fillMaxSize()) {
        val top = size.height * (1f - at.value * 1.6f)
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.25f to Color(0xCCFFC14D), 0.5f to Color(0xF2FF6A2B), 0.8f to Color(0xCC8E2BFF), 1f to Color.Transparent, startY = top, endY = top + size.height * 0.6f))
    }
}

/** Asks the keyboard not to learn from what is typed. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Untaught(on: Boolean, content: @Composable () -> Unit) = InterceptPlatformTextInput({ request, next ->
    next.startInputMethod(if (!on) request else PlatformTextInputMethodRequest { info -> request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING } })
}, content)
