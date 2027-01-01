package app.pineapple.ui

import app.pineapple.browser.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.browser.Browser
import app.pineapple.pilot.Flight
import app.pineapple.pilot.Maker
import app.pineapple.pilot.Pilot
import app.pineapple.pilot.Question

/** Ask for something, or choose who thinks first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PilotSheet(browser: Browser, words: String, onClose: () -> Unit) = Drawer(onClose) {
    PilotContent(browser.pilot, words, browser.current != null, { browser.open(it) }, onClose)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PilotContent(pilot: Pilot, words: String, onPage: Boolean, open: (String) -> Unit, onClose: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
    var setting by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Pilot", Modifier.semantics { heading() }, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
            Text(if (pilot.ready && !setting) "Say what you want done. Watch it happen." else "Choose who does the thinking", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (pilot.ready) TextButton({ setting = !setting }) { Text(if (setting) "Back" else pilot.maker!!.label) }
    }
    if (pilot.ready && !setting) Goal(pilot, words, onPage, onClose) else Setup(pilot, { onClose(); open(it) }, { onClose(); pilot.signIn() }, { onClose(); pilot.rehearse() }) { setting = false }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Goal(pilot: Pilot, words: String, onPage: Boolean, onClose: () -> Unit) {
    var text by remember { mutableStateOf(words) }
    // Someone who spoke gets a spoken answer.
    var spoken by remember { mutableStateOf(false) }
    fun go(goal: String, aloud: Boolean = spoken) { if (goal.isBlank()) return; onClose(); pilot.start(goal, aloud) }
    val hears = pilot.hears
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { pilot.deafen() } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { pilot.deafen() }
    // What was heard is added to what is already there, and waits to be checked.
    fun listen() { val before = text.trim(); pilot.listen { text = if (before.isEmpty()) it else "$before $it"; spoken = true } }
    OutlinedTextField(
        if (hears == Pilot.Hears.NOTHING || pilot.saying.isEmpty()) text else listOf(text.trim(), pilot.saying).filter { it.isNotEmpty() }.joinToString(" "), { text = it }, Modifier.fillMaxWidth(), readOnly = hears != Pilot.Hears.NOTHING, placeholder = { Text(when (hears) { Pilot.Hears.LISTENING -> "Listening. Stops when you do"; Pilot.Hears.WRITING -> "Writing it down"; else -> "Find a quiet hotel in Goa under ₹4,000" }) }, shape = MaterialTheme.shapes.extraLarge, maxLines = 5,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go(text) }),
        trailingIcon = { if (hears == Pilot.Hears.NOTHING) IconButton(::listen) { Icon(Glyphs.Mic, "Speak") } },
    )
    if (hears != Pilot.Hears.NOTHING) VoiceStrip({ pilot.level }, { pilot.beat }, hears == Pilot.Hears.WRITING, pilot::deafen, pilot::heard, Modifier.fillMaxWidth())
    pilot.unheard?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    Button({ go(text) }, Modifier.fillMaxWidth(), enabled = text.isNotBlank() && hears == Pilot.Hears.NOTHING) { Text("Fly") }
    if (pilot.live == Pilot.Live.OFF) FilledTonalButton({ onClose(); pilot.goLive() }, Modifier.fillMaxWidth(), enabled = hears == Pilot.Hears.NOTHING) { Icon(Glyphs.Mic, null, Modifier.size(20.dp)); Text("Talk hands-free", Modifier.padding(start = 8.dp)) }
    else OutlinedButton(pilot::hush, Modifier.fillMaxWidth()) { Text("Turn off hands-free") }
    val ideas = (if (onPage) listOf("Sum up this page in five points", "What is the catch here?") else emptyList()) + pilot.recent.filter { it != words }.take(3)
    if (ideas.isNotEmpty()) Group(if (onPage) "Try" else "Again") { ideas.forEach { Line(it, onClick = { go(it, false) }) } }
    Text("${pilot.maker!!.label} gets your request and the text of the pages Pilot works on. ${if (pilot.whisper.ready) "When you speak, only this phone listens." else pilot.hearer?.let { "When you speak, ${it.label} gets the recording." } ?: "When you speak, your phone's own recognizer listens."} It asks before it buys, sends or deletes, and leaves passwords and cards to you. It can make mistakes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Setup(pilot: Pilot, open: (String) -> Unit, signIn: () -> Unit, rehearse: () -> Unit, onDone: () -> Unit) {
    var picked by remember { mutableStateOf(pilot.getting) }
    val clipboard = LocalContext.current.getSystemService(android.content.ClipboardManager::class.java)
    var key by remember { mutableStateOf("") }
    var address by remember { mutableStateOf(pilot.address()) }
    val had = remember { pilot.maker to pilot.model }
    LaunchedEffect(pilot.maker, pilot.busy) { if (!pilot.busy && pilot.maker != null && pilot.maker == picked && pilot.trouble == null && had.first != pilot.maker && pilot.ready) { pilot.getting = null; onDone() } }
    LaunchedEffect(Unit) { pilot.trouble = null; pilot.loadModels() }
    // The key being pasted is only for hearing.
    var voice by remember { mutableStateOf(false) }
    LaunchedEffect(pilot.hearer) { if (voice && pilot.hearer != null) { voice = false; picked = null } }
    if (pilot.maker != null && picked == null) {
        val h = pilot.hearer; val w = pilot.whisper; val mic = Symbol(Glyphs.Mic)
        Group("Voice", if (h == null && !w.ready) "Your phone's recognizer listens now, and ${pilot.maker!!.label} corrects it." else null) {
            if (w.fits || w.ready) {
                val got = w.arrived
                val small = app.pineapple.pilot.Ear.SMALL; val base = app.pineapple.pilot.Ear.BASE
                if (w.ready) Line("Your phone hears you", if (w.ear == small) "Works offline. Recordings stay on the phone" else "The smaller model. Works offline, recordings stay on the phone", leading = mic, on = true) { TextButton(w::delete) { Text("Delete") } }
                if (got != null) Line("Downloading", "${(got * (w.coming ?: small).megabytes).toInt()} of ${(w.coming ?: small).megabytes} MB", leading = mic) { TextButton(w::cancel) { Text("Cancel") } }
                else {
                    if (!w.ready) Line("Hear me on this phone", w.trouble ?: "${w.advised.megabytes} MB download. Works offline, recordings stay on the phone", { w.download() }, mic)
                    if (w.advised == small && w.ear != small && w.ready) Line("Hear me better", w.trouble ?: "Whisper Small, ${small.megabytes} MB. Makes about half as many mistakes", { w.download(small) }, mic)
                    if (w.advised == small && !w.ready) Line("Use the smaller one", "Whisper Base, ${base.megabytes} MB. Quicker, more mistakes", { w.download(base) }, mic)
                }
            }
            if (h == null) Line("Hear me with Groq", "Better for other languages. A free key, used only for your voice", { picked = Maker.GROQ; voice = true; key = ""; pilot.trouble = null }, mic)
            else if (!w.ready || h != pilot.maker) Line("${h.label} hears you", if (w.ready) "When the voice on this phone is deleted" else if (h == pilot.maker) "The same key as for thinking" else "Only for turning speech into text", leading = mic) { if (h != pilot.maker) TextButton(pilot::forgetVoiceKey) { Text("Forget key") } }
        }
    }
    if (picked == null) Group("Try it without an account") { Line("Watch a practice flight", "Pilot shops for a kettle in a made-up shop on your phone", rehearse, Symbol(Glyphs.Pilot)) }
    Group(if (picked == null) "Use it for real" else null) {
        // Once one is picked the rest step aside, so its key field is right there.
        Maker.entries.filter { picked == null || it == picked }.forEach { m ->
            Line(m.title, m.detail, { if (m == Maker.CHATGPT) { if (pilot.maker != m) signIn() } else { picked = if (picked == m) null else m; voice = false; key = ""; pilot.trouble = null } }, on = pilot.maker == m) { if (pilot.maker == m) Icon(Glyphs.Check, "In use", tint = MaterialTheme.colorScheme.primary) }
        }
    }
    val m = picked
    if (m != null && m != Maker.CHATGPT) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (m == Maker.GEMINI) Text("1. Tap Get a free key and sign in with your Google account.\n2. Tap Create API key, then copy it.\n3. Open Pilot again and tap Paste.\n\nThe free plan allows a few steps a minute, so Pilot pauses at times. Google may use what is sent on it to improve its products, so keep private pages out.", style = MaterialTheme.typography.bodyMedium)
        if (m == Maker.OWN) OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Address") }, supportingText = { Text("For a provider, what its docs call the base URL") }, singleLine = true, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(if (m == Maker.OWN) "Key, if it needs one" else "${m.label.removeSuffix(" key")} API key") }, singleLine = true, trailingIcon = { TextButton({ clipboard?.primaryClip?.getItemAt(0)?.text?.let { key = it.toString().trim() } }) { Text("Paste") } }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button({ if (voice) pilot.useVoiceKey(m, key) else pilot.useKey(m, key, address) }, enabled = !pilot.busy) { Text("Connect") }
            if (m.keys.isNotEmpty()) TextButton({ pilot.getting = m; open(m.keys) }) { Text(if (m == Maker.GEMINI) "Get a free key" else "Get a key") }
            if (pilot.busy) LoadingIndicator(Modifier.size(32.dp))
        }
        pilot.trouble?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
        Text("Kept on this phone, locked by its secure hardware.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (pilot.maker != null) {
        var find by remember(pilot.maker) { mutableStateOf("") }
        val found = pilot.models.filter { it.contains(find.trim(), true) }
        if (pilot.models.size > 12 || pilot.models.isEmpty() && !pilot.busy) OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), label = { Text(if (pilot.models.isEmpty()) "Model name" else "Find one of ${pilot.models.size} models") }, singleLine = true, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
        val shown = (listOfNotNull(pilot.model) + found).distinct().take(12)
        if (shown.isNotEmpty() || find.isNotBlank()) Group("Model") { if (found.isEmpty() && find.isNotBlank()) Line("Use “${find.trim()}”", onClick = { pilot.choose(find.trim()); find = "" }); shown.forEach { id -> Line(id, onClick = { pilot.choose(id) }, on = pilot.model == id) { if (pilot.model == id) Icon(Glyphs.Check, "Selected", tint = MaterialTheme.colorScheme.primary) } } }
        TextButton({ pilot.disconnect() }) { Text(if (pilot.maker == Maker.CHATGPT) "Sign out of ChatGPT" else "Forget this key", color = MaterialTheme.colorScheme.error) }
    }
}

/** Light along the edges of the screen for as long as the microphone may be on. It brightens with the voice. */
@Composable
fun Glow(pilot: Pilot) {
    // Next to the theme's color and at full strength: the color itself is too dark to look like light, and would vanish on its own background.
    val base = MaterialTheme.colorScheme.primary
    val color = remember(base) { val h = FloatArray(3); android.graphics.Color.colorToHSV(base.toArgb(), h); Color.hsv((h[0] + 338f) % 360f, 0.8f, 1f) }
    val bright by animateFloatAsState(when (pilot.live) { Pilot.Live.OFF -> 0f; Pilot.Live.LISTENING -> 0.6f + 0.4f * pilot.level; else -> 0.35f }, spring(1f, 300f), label = "glow")
    val gone by remember { derivedStateOf { bright == 0f } }
    if (gone) return
    // Drawn once; only its strength changes.
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = bright }.drawBehind {
        val w = 28.dp.toPx(); val on = color.copy(alpha = 0.9f); val off = color.copy(alpha = 0f)
        drawRect(Brush.verticalGradient(listOf(on, off), 0f, w), size = Size(size.width, w))
        drawRect(Brush.verticalGradient(listOf(off, on), size.height - w, size.height), Offset(0f, size.height - w), Size(size.width, w))
        drawRect(Brush.horizontalGradient(listOf(on, off), 0f, w), size = Size(w, size.height))
        drawRect(Brush.horizontalGradient(listOf(off, on), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height))
    })
}

/** Says that hands-free is on, and turns it off. */
@Composable
fun LiveBar(pilot: Pilot, modifier: Modifier) {
    Pane(modifier.appear().fillMaxWidth(), 28f, lift = 12.dp) {
        Row(Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            VoiceWell(pilot.live.label, { pilot.level }, { pilot.beat }, pilot.live == Pilot.Live.LISTENING, Modifier.weight(1f))
            Button(pilot::hush) { Text("Turn off") }
        }
    }
}

/** What Pilot is doing, above the dock. The page stays in view, and Stop is always there. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PilotBar(flight: Flight, modifier: Modifier, onStop: () -> Unit, onAgain: () -> Unit, onCopy: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Pane(modifier.appear().fillMaxWidth(), 28f, lift = 12.dp, inner = Modifier.animateContentSize(spring(Spring.DampingRatioNoBouncy, 900f))) {
        val q = flight.question
        when {
            flight.over -> Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
                SelectionContainer(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite }) { Text(flight.result.orEmpty(), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge, color = if (flight.failed) scheme.error else scheme.onSurface) }
                Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                    if (!flight.failed) TextButton({ onCopy(flight.result.orEmpty()) }) { Text("Copy") }
                    TextButton(onAgain) { Text(if (flight.failed) "Try again" else "Ask more") }
                    TextButton(onStop) { Text("Close") }
                }
            }
            q != null -> Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
                Text(q.text, Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Assertive }, style = MaterialTheme.typography.titleMedium)
                if (q.kind == Question.Kind.ANSWER) {
                    var text by remember(q) { mutableStateOf("") }
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) q.answer(text) }))
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { FilledTonalButton(onStop, Modifier.weight(1f)) { Text("Stop") }; Button({ q.answer(text) }, Modifier.weight(1f), text.isNotBlank()) { Text("Answer") } }
                } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ if (q.kind == Question.Kind.YOURS) onStop() else q.answer(null) }, Modifier.weight(1f)) { Text(if (q.kind == Question.Kind.YOURS) "Stop" else "Don't") }
                    Button({ q.answer("yes") }, Modifier.weight(1f)) { Text(if (q.kind == Question.Kind.YOURS) "Continue" else "Allow") }
                }
            }
            else -> Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                LoadingIndicator(Modifier.size(36.dp))
                AnimatedContent(flight.steps.lastOrNull() ?: "Looking at the page", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, label = "step") { Text(it, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                IconButton(onStop) { Icon(Glyphs.Close, "Stop Pilot") }
            }
        }
    }
}
