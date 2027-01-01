package app.pineapple.ui

import app.pineapple.browser.*
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.browser.Browser
import app.pineapple.browser.Tab
import app.pineapple.core.Space
import app.pineapple.core.Urls

/** The open tabs, and only those: spaces side by side, each with its pinned tabs and today's. */
@Composable
fun Overview(browser: Browser, modifier: Modifier, onDrag: (Float) -> Unit, onDragEnd: (Float) -> Unit, onClose: () -> Unit, onPrivate: () -> Unit, onNew: () -> Unit, onSettings: () -> Unit) {
    val frame = LocalFrame.current
    val pager = rememberPagerState(browser.spaces.indexOfFirst { it.id == browser.space }.coerceAtLeast(0)) { browser.spaces.size }
    LaunchedEffect(pager.settledPage) { browser.spaces.getOrNull(pager.settledPage)?.let { browser.lookAt(it.id) } }
    LaunchedEffect(browser.space) { val at = browser.spaces.indexOfFirst { it.id == browser.space }; if (at >= 0 && at != pager.settledPage) pager.animateScrollToPage(at) }
    var editing by remember { mutableStateOf<Space?>(null) }
    var adding by remember { mutableStateOf(false) }
    // Tabs chosen with a long press. One that closes itself drops out, because only open tabs count.
    var picked by remember(browser.space) { mutableStateOf(emptySet<String>()) }
    val chosen = browser.tabs.filter { it.id in picked }
    val pick = { t: Tab -> picked = if (t.id in picked) picked - t.id else picked + t.id }
    if (chosen.isNotEmpty()) androidx.activity.compose.BackHandler { picked = emptySet() }

    Column(modifier.fillMaxSize().page().statusBarsPadding().navigationBarsPadding()) {
        val handle = Modifier.draggable(rememberDraggableState(onDrag), Orientation.Vertical, onDragStopped = { onDragEnd(it) })
        Box(handle.fillMaxWidth().height(28.dp), Alignment.Center) { Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))) }
        SpaceBar(browser, { browser.lookAt(it.id) }, { editing = it }, { adding = true })
        HorizontalPager(pager, Modifier.weight(1f), key = { browser.spaces[it].id }) { at ->
            val space = browser.spaces.getOrNull(at) ?: return@HorizontalPager
            SpacePage(browser, space, chosen, pick, onClose)
        }
        if (chosen.isNotEmpty()) ChosenBar(browser, chosen) { picked = emptySet() } else Box(handle.fillMaxWidth().height(80.dp).padding(horizontal = 12.dp)) {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            IconButton(onSettings, Modifier.align(Alignment.CenterStart)) { Icon(Glyphs.Settings, "Settings", tint = quiet) }
            FilledIconButton(onNew, Modifier.align(Alignment.Center).size(64.dp)) { Icon(Glyphs.Plus, "New tab", Modifier.size(28.dp)) }
            Row(Modifier.align(Alignment.CenterEnd)) {
                if (browser.privateTabs().isNotEmpty()) IconButton({ browser.burn() }) { Icon(Glyphs.Fire, "Burn private tabs", tint = quiet) }
                IconButton(onPrivate) { Icon(Glyphs.Hidden, "Private tab", tint = quiet) }
            }
        }
    }
    if (adding) SpaceDialog(null, browser.spaces.size, { n, c, own -> browser.addSpace(n, c, own); adding = false }, null) { adding = false }
    editing?.let { s ->
        SpaceDialog(s, s.color, { n, c, _ -> browser.editSpace(s.id, n, c); editing = null }, if (browser.spaces.size > 1) ({ browser.removeSpace(s.id); editing = null }) else null) { editing = null }
    }
}

/** The spaces by name, at the top. With [onEdit], a tap on the one in use edits it. */
@Composable
internal fun SpaceBar(browser: Browser, onPick: (Space) -> Unit, onEdit: ((Space) -> Unit)? = null, onAdd: (() -> Unit)? = null) {
    val at = browser.spaces.indexOfFirst { it.id == browser.space }.coerceAtLeast(0)
    val row = androidx.compose.foundation.lazy.rememberLazyListState(at)
    LaunchedEffect(at) { if (row.layoutInfo.visibleItemsInfo.none { it.index == at && it.offset >= 0 && it.offset + it.size <= row.layoutInfo.viewportEndOffset }) row.animateScrollToItem(at) }
    androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth(), row, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        items(browser.spaces.size, { browser.spaces[it].id }) { n ->
            val s = browser.spaces[n]; val on = n == at; val scheme = MaterialTheme.colorScheme
            Box(Modifier.height(48.dp).clip(CircleShape).clickable(onClickLabel = if (on && onEdit != null) "Edit" else null, role = Role.Tab) { if (on) onEdit?.invoke(s) else onPick(s) }.semantics(mergeDescendants = true) { contentDescription = s.name; selected = on }, Alignment.Center) {
                Row(Modifier.height(40.dp).clip(CircleShape).background(if (on) scheme.surfaceContainerHigh else Color.Transparent).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(swatch(s.color), CircleShape))
                    Text(s.name, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.labelLarge, color = if (on) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (on && onEdit != null) Icon(Glyphs.Down, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                }
            }
        }
        if (onAdd != null) item("add") { IconButton(onAdd) { Icon(Glyphs.Plus, "New space", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

/** A space's colour: a small circle that grows and gets a ring when chosen. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Dot(color: Color, on: Boolean, ring: Color) {
    val size by animateDpAsState(if (on) 28.dp else 16.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "dot")
    Box(Modifier.size(size).then(if (on) Modifier.border(2.dp, ring.copy(alpha = 0.7f), CircleShape).padding(5.dp) else Modifier).background(color, CircleShape))
}

@Composable
private fun SpacePage(browser: Browser, space: Space, chosen: List<Tab>, onPick: (Tab) -> Unit, onClose: () -> Unit) {
    val tabs = browser.list(space.id)
    val pinned = tabs.filter { it.info.pinned }
    val today = tabs.filter { !it.info.pinned }
    // Short lists sit at the bottom, near the thumb.
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (tabs.isEmpty()) item("empty", { GridItemSpan(maxLineSpan) }) { Text("No open tabs", Modifier.fillMaxWidth().padding(bottom = 24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(pinned, { it.id }, { GridItemSpan(maxLineSpan) }) { TabRow(browser, it, Modifier.animateItem().swipeAway(Orientation.Horizontal) { browser.dismiss(listOf(it)) }, it in chosen, chosen.isNotEmpty(), onPick, onClose) }
        if (today.isNotEmpty()) item("today", { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Header("Today", Modifier.weight(1f))
                if (space.id == browser.space) TidyButton(browser)
                TextButton({ browser.clearToday(space.id) }) { Text("Clear all") }
            }
        }
        items(today, { it.id }) { t -> TabCard(browser, t, Modifier.animateItem().padding(bottom = 16.dp).swipeAway(Orientation.Horizontal) { browser.dismiss(listOf(t)) }, t in chosen, chosen.isNotEmpty(), onPick, onClose) }
    }
}

/** Offered only when there is something to tidy. Undo brings everything back. */
@Composable
fun TidyButton(browser: Browser) {
    val finished = browser.clutter()
    if (finished.isNotEmpty()) TextButton({ browser.dismiss(finished) }) { Text("Tidy up ${finished.size}") }
}

@Composable
private fun TabCard(browser: Browser, tab: Tab, modifier: Modifier, picked: Boolean, picking: Boolean, onPick: (Tab) -> Unit, onClose: () -> Unit) {
    val on = if (picking) picked else tab == browser.current
    val source = remember { MutableInteractionSource() }
    Box(modifier.combinedClickable(source, null, onLongClickLabel = "Choose several", onLongClick = { onPick(tab) }) { if (picking) onPick(tab) else { browser.select(tab); onClose() } }.semantics { selected = on }) {
        TabFace(tab, browser.previews[tab.id], browser.icons, on, morph(source, 18.dp, 12.dp), Modifier.fillMaxWidth().aspectRatio(0.86f), 48.dp) { CloseOrTick(browser, tab, picked, picking, onPick) }
    }
}

/** A card's cross closes one tab. While choosing, it shows the choice instead, so nothing closes by a slip. */
@Composable
private fun CloseOrTick(browser: Browser, tab: Tab, picked: Boolean, picking: Boolean, onPick: (Tab) -> Unit, plain: Boolean = false) {
    // On a picture that may be light or dark, so it brings its own ground.
    if (!picking) return IconButton({ browser.dismiss(listOf(tab)) }) { Box(Modifier.size(26.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), Alignment.Center) { Icon(Glyphs.Close, "Close tab", Modifier.size(15.dp), tint = Color.White) } }
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(48.dp).clickable { onPick(tab) }, Alignment.Center) {
        Box(Modifier.size(22.dp).clip(CircleShape).then(if (picked) Modifier.background(scheme.primary) else if (plain) Modifier.border(2.dp, scheme.onSurfaceVariant, CircleShape) else Modifier.background(Color.Black.copy(alpha = 0.35f)).border(2.dp, Color.White, CircleShape)), Alignment.Center) {
            if (picked) Icon(Glyphs.Check, "Chosen", Modifier.size(16.dp), tint = scheme.onPrimary)
        }
    }
}

/** What can be done with the chosen tabs. Private ones can only be closed. */
@Composable
private fun ChosenBar(browser: Browser, chosen: List<Tab>, onDone: () -> Unit) {
    val open = chosen.filter { !it.info.private }
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onDone) { Icon(Glyphs.Close, "Stop choosing") }
        Text("${chosen.size} chosen", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        if (open.isNotEmpty()) {
            val pin = open.any { !it.info.pinned }
            IconButton({ browser.pin(open, pin); onDone() }) { Icon(Glyphs.Pin, if (pin) "Pin" else "Unpin") }
            IconButton({
                val links = open.joinToString("\n") { Urls.clean(it.info.url) }
                context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, links), null))
                onDone()
            }) { Icon(Glyphs.Share, "Share links") }
        }
        androidx.compose.material3.Button({ browser.dismiss(chosen); onDone() }) { Text("Close") }
    }
}

@Composable
private fun TabRow(browser: Browser, tab: Tab, modifier: Modifier, picked: Boolean, picking: Boolean, onPick: (Tab) -> Unit, onClose: () -> Unit) {
    val on = if (picking) picked else tab == browser.current
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (on) MaterialTheme.colorScheme.surfaceContainerHigh else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onLongClickLabel = "Choose several", onLongClick = { onPick(tab) }) { if (picking) onPick(tab) else { browser.select(tab); onClose() } }.semantics { selected = on; customActions = listOf(androidx.compose.ui.semantics.CustomAccessibilityAction("Close tab") { browser.dismiss(listOf(tab)); true }) }.padding(start = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        TabIcon(tab.info, browser.icons)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(if (tab.info.private) "Private tab" else tab.info.title.ifEmpty { Urls.host(tab.info.url) }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (picking) CloseOrTick(browser, tab, picked, true, onPick, plain = true) else Box(Modifier.size(48.dp), Alignment.Center) { Icon(Glyphs.Pin, "Pinned", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SpaceDialog(space: Space?, color: Int, onSave: (String, Int, Boolean) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(space?.name.orEmpty()) }
    var pick by remember { mutableIntStateOf(if (color in COLOR_CHOICES) color else color.mod(SPACE_HUES.size)) }
    var own by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (space == null) "New space" else "Edit space") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (space?.ownLogins == true) Text("Has its own sign-ins", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    COLOR_CHOICES.forEach { i ->
                        Box(Modifier.size(30.dp).clip(CircleShape).clickable { pick = i }.semantics { contentDescription = colorName(i); selected = i == pick }, Alignment.Center) { Dot(swatch(i), i == pick, MaterialTheme.colorScheme.onSurface) }
                    }
                }
                if (space == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) { Text("Separate sign-ins"); Text("Use a second Google account here, for example", style = MaterialTheme.typography.bodySmall) }
                    Switch(own, { own = it })
                }
                if (onDelete != null) TextButton(onDelete) { Text(if (space?.ownLogins == true) "Delete space, tabs and sign-ins" else "Delete space and its tabs", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton({ onSave(name, pick, own) }) { Text(if (space == null) "Create" else "Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
