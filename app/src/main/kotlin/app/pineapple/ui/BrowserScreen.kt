package app.pineapple.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.pineapple.browser.Browser
import app.pineapple.browser.Tab
import app.pineapple.core.HdrApp
import app.pineapple.core.Tabs
import app.pineapple.core.Urls
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoView
import kotlin.math.abs
import kotlin.math.roundToInt

/** What is open above the page. Only one at a time. */
sealed interface Layer {
    data object None : Layer
    class Command(val newTab: Boolean) : Layer
    data object Menu : Layer
    data object Find : Layer
    data object Settings : Layer
    data object History : Layer
}

/** Stiff and critically damped: settles in about 150 ms and never wobbles under a page. */
private val Snap = spring<Float>(Spring.DampingRatioNoBouncy, 1400f)
private val Card = RoundedCornerShape(20.dp)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BrowserScreen(browser: Browser, immersive: (Boolean) -> Unit = {}, becomeDefault: () -> Unit = {}, page: @Composable (Tab, Modifier) -> Unit = { t, m -> Page(browser, t, m) }) {
    PineappleTheme(browser.spaceOf().color) {
        val frame = LocalFrame.current
        val scope = rememberCoroutineScope()
        val haptics = LocalHapticFeedback.current
        var layer by remember { mutableStateOf<Layer>(Layer.None) }
        var width by remember { mutableIntStateOf(1) }
        var height by remember { mutableIntStateOf(1) }
        val slide = remember { Animatable(0f) }
        // 0 is closed, 1 is open. Read only in layout, so dragging never recomposes.
        val overview = remember { Animatable(0f) }
        var overviewShown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { snapshotFlow { overview.value > 0f }.collect { overviewShown = it } }
        fun showOverview(open: Boolean) { if (open) browser.capture(); scope.launch { overview.animateTo(if (open) 1f else 0f, Snap) } }

        val tab = browser.current
        val full = browser.fullScreen
        LaunchedEffect(full) { immersive(full) }

        Box(Modifier.fillMaxSize().drawBehind { drawRect(frame.value) }.onSizeChanged { width = it.width; height = it.height }) {
            Column(if (full) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (full) 0.dp else 6.dp)) {
                    if (tab != null) {
                        Box(Modifier.fillMaxSize().offset { IntOffset(slide.value.roundToInt(), 0) }) {
                            page(tab, Modifier.fillMaxSize())
                            if (!tab.painted) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                                val seen = browser.previews[tab.id]
                                if (seen != null) Preview(tab.info.url, seen, browser.icons, Modifier.fillMaxSize(), 64.dp) else LoadingIndicator(Modifier.align(Alignment.Center))
                            }
                            if (!full) { Corners(); Loading(tab) }
                        }
                        if (!full) for (step in intArrayOf(-1, 1)) Neighbour(browser, step, Modifier.offset { IntOffset((slide.value + step * width).roundToInt(), 0) })
                    } else Start(browser) { layer = Layer.Command(true) }
                }
                if (!full) {
                    if (layer == Layer.Find) FindBar(browser) { browser.endFind(); layer = Layer.None }
                    else if (!WindowInsets.isImeVisible) Dock(
                        browser, tab,
                        onType = { layer = Layer.Command(tab == null) }, onMenu = { layer = Layer.Menu }, onTabs = { showOverview(true) },
                        onSlide = { dx ->
                            val step = if (slide.value + dx < 0) 1 else -1
                            val end = Tabs.neighbour(browser.tabs.map { it.info }, browser.space, browser.current?.id, step) == null
                            scope.launch { slide.snapTo(slide.value + if (end) dx / 4 else dx) }
                        },
                        onSlideEnd = { v ->
                            val x = slide.value
                            val step = if (x < 0) 1 else -1
                            val go = abs(x) > width * 0.3f || (abs(v) > 900f && (v < 0) == (x < 0))
                            scope.launch {
                                if (go && Tabs.neighbour(browser.tabs.map { it.info }, browser.space, browser.current?.id, step) != null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    slide.animateTo(-step * width.toFloat(), Snap, v)
                                    browser.swipe(step)
                                    slide.snapTo(0f)
                                } else {
                                    if (go && step == 1) layer = Layer.Command(true)
                                    slide.animateTo(0f, Snap)
                                }
                            }
                        },
                        onLift = { dy -> scope.launch { overview.snapTo((overview.value - dy / (height * 0.7f)).coerceIn(0f, 1f)) } },
                        onLiftEnd = { v -> showOverview(v < -500f || (v < 500f && overview.value > 0.3f)) },
                    )
                }
            }
            if (overviewShown) Overview(
                browser, Modifier.offset { IntOffset(0, ((1 - overview.value) * height).roundToInt()) },
                onDrag = { dy -> scope.launch { overview.snapTo((overview.value - dy / height).coerceIn(0f, 1f)) } },
                onDragEnd = { v -> showOverview(v < 500f && overview.value > 0.75f) },
                onClose = { showOverview(false) }, onNew = { layer = Layer.Command(true); showOverview(false) }, onSettings = { layer = Layer.Settings },
            )
            when (val l = layer) {
                is Layer.Command -> CommandBar(browser, l.newTab || tab == null) { layer = Layer.None }
                Layer.Menu -> if (tab != null) PageMenu(browser, tab, onClose = { layer = Layer.None }, onFind = { layer = Layer.Find }, onHistory = { layer = Layer.History }, onSettings = { layer = Layer.Settings }) else layer = Layer.Settings
                Layer.Settings -> SettingsPage(browser, becomeDefault, { layer = Layer.History }) { layer = Layer.None }
                Layer.History -> HistoryPage(browser) { layer = Layer.None }
                Layer.Find, Layer.None -> {}
            }
            Dialogs(browser)
            Notice(browser, Modifier.align(Alignment.BottomCenter))
        }

        // The innermost open thing closes first.
        BackHandler(tab != null || overviewShown || layer != Layer.None) {
            when {
                layer != Layer.None -> { if (layer == Layer.Find) browser.endFind(); layer = Layer.None }
                overviewShown -> showOverview(false)
                !browser.back() -> browser.home()
            }
        }
    }
}

/** The engine's own surface: pages are drawn straight to the screen, never through the interface. */
@Composable
private fun Page(browser: Browser, tab: Tab, modifier: Modifier) {
    val cover = MaterialTheme.colorScheme.surface.toArgb()
    AndroidView({ GeckoView(it).also { v -> browser.view = v } }, modifier, onRelease = { if (browser.view === it) browser.view = null; it.releaseSession() }) { view ->
        val session = tab.session
        if (view.session !== session) {
            view.releaseSession()
            if (session != null) { view.coverUntilFirstPaint(cover); view.setSession(session) }
        }
    }
}

/** Rounds the page by painting the frame over its corners, which costs nothing compared with clipping a live surface. */
@Composable
private fun Corners() {
    val frame = LocalFrame.current
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        path.reset()
        path.fillType = PathFillType.EvenOdd
        path.addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
        path.addRoundRect(RoundRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size), CornerRadius(20.dp.toPx())))
        drawPath(path, frame.value)
    }
}

/** Present only while loading, so an idle page animates nothing. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Loading(tab: Tab) {
    val loading by remember(tab) { derivedStateOf { tab.progress < 1f } }
    if (loading) LinearWavyProgressIndicator({ tab.progress }, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 5.dp), trackColor = Color.Transparent)
}

/** A light stand-in for the tab being swiped to; the real page appears when the swipe lands. */
@Composable
private fun Neighbour(browser: Browser, step: Int, modifier: Modifier) {
    val id = Tabs.neighbour(browser.tabs.map { it.info }, browser.space, browser.current?.id, step)?.id ?: return
    val info = browser.tabs.firstOrNull { it.id == id }?.info ?: return
    Surface(modifier.fillMaxSize(), shape = Card, color = MaterialTheme.colorScheme.surface) {
        val preview = browser.previews[id]
        if (preview != null) Preview(info.url, preview, browser.icons, Modifier.fillMaxSize(), 64.dp) else Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            SiteIcon(info.url, browser.icons, 64.dp)
            Text(info.title.ifEmpty { Urls.host(info.url) }, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Start(browser: Browser, onType: () -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), Arrangement.Bottom) {
    Text(browser.spaceOf().name, Modifier.padding(start = 6.dp, bottom = 20.dp), fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, color = MaterialTheme.colorScheme.onBackground)
    val recent = remember(browser.visits, browser.space) { browser.recent() }
    if (recent.isNotEmpty()) {
        Header("Jump back in", Modifier.padding(start = 6.dp, bottom = 4.dp))
        recent.forEach { v ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { browser.open(v.url) }.padding(horizontal = 8.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                SiteIcon(v.url, browser.icons)
                Text(v.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Urls.host(v.url), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    FavoriteGrid(browser) {}
    Surface(onType, Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 14.dp).height(60.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Search or enter address", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FavoriteGrid(browser: Browser, space: String = browser.space, onOpen: () -> Unit) {
    val all = browser.favorites[space].orEmpty()
    if (all.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { f ->
                    val source = remember { MutableInteractionSource() }
                    Surface({ browser.openFavorite(f); onOpen() }, Modifier.weight(1f), shape = morph(source, 24.dp, 12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, interactionSource = source) {
                        Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            SiteIcon(f.url, browser.icons, 34.dp)
                            Text(f.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Everything within thumb reach: tap to type, drag sideways for tabs, drag up for the overview. */
@Composable
private fun Dock(
    browser: Browser, tab: Tab?, onType: () -> Unit, onMenu: () -> Unit, onTabs: () -> Unit,
    onSlide: (Float) -> Unit, onSlideEnd: (Float) -> Unit, onLift: (Float) -> Unit, onLiftEnd: (Float) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val slide by rememberUpdatedState(onSlide)
    val slideEnd by rememberUpdatedState(onSlideEnd)
    val lift by rememberUpdatedState(onLift)
    val liftEnd by rememberUpdatedState(onLiftEnd)
    val sideways by rememberUpdatedState(tab != null)
    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var first = Offset.Zero
            val start = awaitTouchSlopOrCancellation(down.id) { c, over -> first = over; c.consume() } ?: return@awaitEachGesture
            val horizontal = abs(first.x) > abs(first.y)
            if (horizontal && !sideways) return@awaitEachGesture
            val speed = VelocityTracker()
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            if (horizontal) slide(first.x) else lift(first.y)
            drag(start.id) { c ->
                speed.addPosition(c.uptimeMillis, c.position)
                val d = c.positionChange()
                if (horizontal) slide(d.x) else lift(d.y)
                c.consume()
            }
            val v = speed.calculateVelocity()
            if (horizontal) slideEnd(v.x) else liftEnd(v.y)
        }
    }
    val ink = MaterialTheme.colorScheme.onBackground
    Row(Modifier.fillMaxWidth().then(gestures).height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (tab == null) { Spacer(Modifier.weight(1f)) } else {
            IconButton({ browser.back() }, enabled = tab.canGoBack || tab.opener != null) { Icon(Icons.AutoMirrored.Default.ArrowBack, "Back") }
            Surface(onType, Modifier.weight(1f).height(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.padding(start = 10.dp, end = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (tab.secure || tab.progress < 1f) SiteIcon(tab.info.url, browser.icons, 24.dp) else Icon(Icons.Default.Warning, "Not secure", tint = MaterialTheme.colorScheme.error)
                    Text(Urls.host(tab.info.url).ifEmpty { tab.info.title }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (tab.changes > 0) Chip("${tab.changes} new", "${tab.changes} new since your last visit. Show next") { browser.nextChange(tab) }
                    HdrButton(browser, tab)
                }
            }
        }
        IconButton(onTabs) { Box(Modifier.semantics { contentDescription = "Tabs" }) { TabsGlyph(ink) } }
        IconButton(onMenu) { Icon(Icons.Default.MoreVert, if (tab == null) "Settings" else "Page menu") }
    }
}

/** Appears only when this page has something that can play in HDR elsewhere. */
@Composable
private fun HdrButton(browser: Browser, tab: Tab) {
    val app = HdrApp.forUrl(tab.info.url)
    val video = tab.video
    if (app == null && video == null) return
    if (app != HdrApp.YOUTUBE) return Chip("HDR", if (app != null) "Open in ${app.label} for HDR" else "Open video in HDR player") { if (app != null) browser.openInApp(app, tab.info.url) else browser.openVideo(video!!) }
    var choosing by remember { mutableStateOf(false) }
    Box {
        Chip("HDR", "HDR options") { choosing = true }
        DropdownMenu(choosing, { choosing = false }) {
            DropdownMenuItem({ Text("Play here in HDR view") }, { choosing = false; browser.openHdrView(tab.info.url) })
            DropdownMenuItem({ Text("Open YouTube app") }, { choosing = false; browser.openInApp(app, tab.info.url) })
        }
    }
}

@Composable
private fun Chip(label: String, description: String, onClick: () -> Unit) = Box(
    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).semantics { contentDescription = description }.padding(horizontal = 12.dp, vertical = 7.dp),
) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer) }

@Composable
private fun Notice(browser: Browser, modifier: Modifier) {
    val text = browser.notice ?: return
    val undo = browser.undo
    LaunchedEffect(text, undo) { delay(if (undo == null) 2600 else 5000); browser.notice = null }
    Surface(modifier.navigationBarsPadding().padding(bottom = 72.dp, start = 24.dp, end = 24.dp), shape = CircleShape, color = MaterialTheme.colorScheme.onSurface) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f, false).padding(start = 20.dp, end = if (undo == null) 20.dp else 4.dp).padding(vertical = 14.dp), color = MaterialTheme.colorScheme.surface, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            if (undo != null) TextButton({ browser.notice = null; undo() }) { Text("Undo", color = MaterialTheme.colorScheme.surface, fontWeight = FontWeight.Bold) }
        }
    }
}
