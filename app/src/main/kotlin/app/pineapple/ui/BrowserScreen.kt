package app.pineapple.ui

import androidx.compose.ui.geometry.RoundRect
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.key
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import app.pineapple.core.Favorite
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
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
import app.pineapple.core.HdrSite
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
    data object Downloads : Layer
    data object Reader : Layer
    data object Later : Layer
    data object Addons : Layer
    data object Site : Layer
    class Pilot(val words: String) : Layer
}

/** Stiff and critically damped: settles in about 150 ms and never wobbles under a page. */
private fun land(threshold: Float) = spring(Spring.DampingRatioNoBouncy, 1400f, threshold)
/** Lands within half a pixel, instead of creeping on for frames nobody can see. */
private val Snap = land(0.5f)
private val Card = RoundedCornerShape(20.dp)
/** The dock, and how much of it the glass one gives back when it is small. */
private val BAR = 60.dp
private val SPARE = 22.dp

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BrowserScreen(browser: Browser, immersive: (Boolean) -> Unit = {}, conceal: (Boolean) -> Unit = {}, becomeDefault: () -> Unit = {}, page: @Composable (Tab, Modifier) -> Unit = { t, m -> val g = LocalGlass.current != null; key(g) { Page(browser, t, m, g) } }) {
    val played = remember { Animatable(if (browser.revealed) 1f else 0f) }
    LaunchedEffect(browser.revealed) { if (browser.revealed) played.animateTo(1f, tween(INTRO_MS, easing = LinearEasing)) }
    val secret = browser.current?.info?.private == true || browser.privacy.here
    PineappleTheme(browser.spaceOf().color, private = secret) { Untaught(secret) { CompositionLocalProvider(LocalIntro provides played.asState(), LocalGlass provides rememberGlass(browser.look)) {
        val intro = LocalIntro.current
        val frame = LocalFrame.current
        val glass = LocalGlass.current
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
        // Carries on at the finger's speed, in screen heights per second.
        fun showOverview(open: Boolean, speed: Float = 0f) { if (open) browser.capture() else browser.settle(); scope.launch { overview.animateTo(if (open) 1f else 0f, land(0.5f / height), speed) } }

        val tab = browser.current
        val glow = MaterialTheme.colorScheme.primaryContainer
        val full = browser.fullScreen
        LaunchedEffect(browser.showDownloads) { if (browser.showDownloads) { layer = Layer.Downloads; browser.showDownloads = false } }
        LaunchedEffect(browser.pilot.wanted) { browser.pilot.wanted?.let { layer = Layer.Pilot(it); browser.pilot.wanted = null } }
        LaunchedEffect(full) { immersive(full) }
        // A new page must not open behind the tab list or Settings.
        val seen = remember { intArrayOf(browser.opened) }
        LaunchedEffect(browser.opened) { if (browser.opened != seen[0]) { seen[0] = browser.opened; layer = Layer.None; if (overview.value > 0f) showOverview(false) } }
        LaunchedEffect(secret) { conceal(secret) }

        Box(Modifier.fillMaxSize().drawBehind { if (tab == null) backdrop(frame.value, glow, intro.value) else drawRect(frame.value) }.onSizeChanged { width = it.width; height = it.height }) {
            // The keyboard for our own search covers the page. Making room for it would lay the whole page out again on every frame.
            val covering = layer != Layer.None && layer != Layer.Find
            var ours by remember { mutableStateOf(false) }
            val ime = WindowInsets.ime
            val density = LocalDensity.current
            LaunchedEffect(covering) { if (covering) ours = true else { withTimeoutOrNull(600) { snapshotFlow { ime.getBottom(density) }.first { it == 0 } }; ours = false } }
            // A page's own keyboard moves it once, to where the keyboard will end up. The dock goes in the same step.
            val target = WindowInsets.imeAnimationTarget
            val typing by remember(target, density) { derivedStateOf { target.getBottom(density) > 0 } }
            val room = if (covering || ours) Modifier else Modifier.windowInsetsPadding(target)
            // Room for the system bars whether or not they are showing. Following them as they slide back after the player resizes the engine's
            // surface many times just as it is created, and the main thread can then wait on the engine's graphics process forever.
            val bar: @Composable () -> Unit = {
                if (layer == Layer.Find) FindBar(browser) { browser.endFind(); layer = Layer.None }
                else if (covering || ours || !typing) Dock(
                    browser, tab, { c -> browser.view?.setVerticalClipping(-(c * with(density) { SPARE.roundToPx() }).roundToInt()) },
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
                                slide.animateTo(0f, Snap, if (go) 0f else v)
                            }
                        }
                    },
                    onLift = { dy -> scope.launch { overview.snapTo((overview.value - dy / (height * 0.7f)).coerceIn(0f, 1f)) } },
                    onLiftEnd = { v -> showOverview(v < -500f || (v < 500f && overview.value > 0.3f), -v / (height * 0.7f)) },
                )
            }
            // Under glass the page runs to the bottom edge and never changes size when the bar does.
            val floating = glass != null
            val nav = if (floating) Modifier else Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            Column((if (full) Modifier.fillMaxSize() else Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility).then(nav).then(room)).backdrop(glass?.takeIf { !full && tab == null })) {
                Box(Modifier.weight(1f).fillMaxWidth().drawBehind { if (floating && tab == null) backdrop(frame.value, glow, intro.value) }.padding(horizontal = if (full || floating && tab != null) 0.dp else 6.dp).then(if (floating && tab == null) Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).padding(bottom = BAR) else Modifier)) {
                    if (tab != null) {
                        // A touch lets go of a held page, so what is under the finger is always live.
                        Box(Modifier.fillMaxSize().offset { IntOffset(slide.value.roundToInt(), 0) }.pointerInput(tab) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.changes.any { it.positionChange().getDistance() > 2f }) { tab.release(); tab.shown = true } } } }) {
                            page(tab, Modifier.fillMaxSize())
                            key(tab.id) { Held(tab); Cover(browser, tab) }
                            if (!full) { if (!floating) Corners(); Loading(tab); Pull(browser, Modifier.align(Alignment.TopCenter)) }
                        }
                        if (!full) for (step in intArrayOf(-1, 1)) Neighbour(browser, step, Modifier.offset { IntOffset((slide.value + step * width).roundToInt(), 0) })
                    } else if (browser.privacy.here) PrivateStart(browser) { layer = Layer.Command(true) } else Start(browser) { layer = Layer.Command(true) }
                }
                if (!full && !floating) bar()
            }
            // Its outline would show around the corners of a sheet.
            val shows = animateFloatAsState(if (covering) 0f else 1f, tween(140), label = "bar")
            if (!full && floating) Box(Modifier.graphicsLayer { alpha = shows.value }.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).then(room)) { bar() }
            if (glass != null) {
                androidx.compose.runtime.SideEffect { glass.backdrop.paged = tab != null }
                // A private page must not shine through the glass of the next one.
                LaunchedEffect(secret) { glass.backdrop.whole = null; glass.backdrop.strip = null }
                if (tab != null && !full && glass.optics != Optics.SOLID) Glimpse(glass, { browser.view }, { maxOf(browser.scrolled, (browser.view as? PageView)?.stirred ?: 0L) }, covering || overviewShown, with(density) { (BAR + 48.dp).roundToPx() + WindowInsets.navigationBarsIgnoringVisibility.getBottom(this) })
            }
            if (!full) Glow(browser.pilot)
            LaunchedEffect(full, secret) { if (full || secret) browser.pilot.hush() }
            androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { browser.pilot.hush() }
            if (!full) Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility).windowInsetsPadding(target).padding(start = 10.dp, end = 10.dp, bottom = if (tab == null) 144.dp else 66.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                browser.pilot.flight?.let { f -> PilotBar(f, Modifier, browser.pilot::stop, { browser.pilot.wanted = if (f.failed) f.goal else "" }, { browser.copy(it, "Answer") }) }
                if (browser.pilot.live != app.pineapple.pilot.Pilot.Live.OFF) LiveBar(browser.pilot, Modifier)
            }
            if (overviewShown) Overview(
                browser, Modifier.offset { IntOffset(0, ((1 - overview.value) * height).roundToInt()) },
                onDrag = { dy -> scope.launch { overview.snapTo((overview.value - dy / height).coerceIn(0f, 1f)) } },
                onDragEnd = { v -> showOverview(v < 500f && overview.value > 0.75f, -v / height) },
                onClose = { showOverview(false) }, onPrivate = { browser.startPrivate(); showOverview(false) }, onNew = { layer = Layer.Command(true); showOverview(false) }, onSettings = { layer = Layer.Settings },
            )
            // The menu is built while nothing is happening and kept, because building its rows in the frame of the tap is what stuttered.
            var ready by remember { mutableStateOf(false) }
            val context = androidx.compose.ui.platform.LocalContext.current
            val roomy = remember { !context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice }
            LaunchedEffect(tab == null) { if (roomy && tab != null) { delay(2200); snapshotFlow { tab.progress >= 1f }.first { it }; delay(300); ready = true } else ready = false }
            val actions = remember { MenuActions({ layer = Layer.None }, { layer = Layer.Find }, { layer = Layer.History }, { layer = Layer.Downloads }, { layer = Layer.Settings }, { layer = Layer.Reader }, { layer = Layer.Site }, { layer = Layer.Later }, { layer = Layer.Addons }) }
            if (layer == Layer.Menu || ready) PageMenu(browser, tab, actions, layer == Layer.Menu)
            when (val l = layer) {
                is Layer.Command -> CommandBar(browser, l.newTab || tab == null) { layer = Layer.None }
                Layer.Menu, Layer.Find, Layer.None -> {}
                is Layer.Pilot -> PilotSheet(browser, l.words) { if (layer is Layer.Pilot) layer = Layer.None }
                Layer.Later -> LaterPage(browser) { layer = Layer.None }
                Layer.Addons -> AddonsPage(browser) { layer = Layer.None }
                Layer.Reader -> if (tab != null) ReaderPage(browser, tab.info.url, tab.info.title, tab.text.orEmpty()) { layer = Layer.None }
                Layer.Site -> if (tab != null) SitePage(browser, tab) { layer = Layer.None }
                Layer.Downloads -> DownloadsPage(browser) { layer = Layer.None }
                Layer.Settings -> SettingsPage(browser, becomeDefault, { layer = Layer.History }, { layer = Layer.Addons }) { layer = Layer.None }
                Layer.History -> HistoryPage(browser) { layer = Layer.None }
            }
            if (secret && browser.privacy.locked) Locked(browser)
            Flames(browser)
            Warm(browser)
            Dialogs(browser)
            Notice(browser, Modifier.align(Alignment.BottomCenter))
        }

        // The innermost open thing closes first.
        BackHandler(tab != null || browser.privacy.here || overviewShown || layer != Layer.None) {
            when {
                secret && browser.privacy.locked -> browser.home()
                layer != Layer.None -> { if (layer == Layer.Find) browser.endFind(); layer = Layer.None }
                overviewShown -> showOverview(false)
                !browser.back() -> browser.home()
            }
        }
    } } }
}

/** Builds the search bar once, off screen, while nothing is happening, so the first real opening is as quick as the rest. */
@Composable
private fun Warm(browser: Browser) {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(1500); on = true; delay(200); on = false }
    if (on) Box(Modifier.fillMaxSize().offset { IntOffset(0, 100_000) }.clearAndSetSemantics {}) { CommandBar(browser, true, warm = true) {} }
}

/** The page being left, exactly as it was, blending into the next one once that has content. */
@Composable
private fun Held(tab: Tab) {
    val now = tab.held
    var last by remember { mutableStateOf<ImageBitmap?>(null) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(now) { if (now != null) { last = now.asImageBitmap(); alpha.snapTo(1f) } else if (last != null) { alpha.animateTo(0f, tween(110)); last = null } }
    val picture = last ?: return
    Canvas(Modifier.fillMaxSize()) { drawImage(picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha.value) }
}

/** What the page looked like last time, until the real one is ready, then a short fade into it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Cover(browser: Browser, tab: Tab) {
    val intro = LocalIntro.current
    val show = tab.painted && tab.shown
    val alpha by animateFloatAsState(if (show) 0f else 1f, if (show) tween(140) else androidx.compose.animation.core.snap(), label = "cover")
    val gone by remember { derivedStateOf { alpha == 0f } }
    if (gone) return
    val frame = LocalFrame.current
    val seen = browser.previews[tab.id]
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.drawBehind { if (intro.value < 1f) drawRect(frame.value) }) {
        // While the app opens, the page rises like a card being dealt.
        Box(Modifier.enter(0).fillMaxSize().clip(Card).background(MaterialTheme.colorScheme.surface)) {
            if (seen != null) Preview(tab.info.url, seen, browser.icons, Modifier.fillMaxSize(), 64.dp) else if (!tab.painted) Column(Modifier.align(Alignment.Center).padding(32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                LoadingIndicator()
                // Without this a private page waiting for Tor looks broken.
                if (tab.info.private && browser.privacy.tor && !browser.tor.ready) Text(if (browser.tor.stuck) "Tor is stuck at ${browser.tor.progress} %. This network may be blocking it" else "Connecting to Tor, ${browser.tor.progress ?: 0} %", textAlign = TextAlign.Center)
            }
        }
    }
}

/** The engine's own surface: pages are drawn straight to the screen, never through the interface. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Page(browser: Browser, tab: Tab, modifier: Modifier, glass: Boolean) {
    // Things a page fixes to its bottom edge stay above the floating bar.
    val bar = if (glass) with(LocalDensity.current) { BAR.roundToPx() + WindowInsets.navigationBarsIgnoringVisibility.getBottom(this) } else 0
    val cover = MaterialTheme.colorScheme.surface.toArgb()
    val haptics = LocalHapticFeedback.current
    val enough = with(LocalDensity.current) { PULL.toPx() }
    AndroidView({ PageView(it, onPull = { d -> if (d > enough && browser.pull <= enough) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate); browser.pull = d }, onLetGo = { done -> if (done && browser.pull > enough) browser.reload(); browser.pull = 0f }, onSearch = { words -> browser.current?.let { browser.searchFor(words, it) } }).also { v -> browser.view = v; if (glass) v.setDynamicToolbarMaxHeight(bar) } }, modifier, onRelease = { if (browser.view === it) browser.view = null; it.releaseSession() }) { view ->
        val session = tab.session
        if (view.session !== session) {
            view.releaseSession()
            if (session != null) { view.coverUntilFirstPaint(cover); view.words?.let { session.selectionActionDelegate = it }; view.setSession(session) }
        }
    }
}

/** Rounds the page by painting the frame over its corners, which costs nothing compared with clipping a live surface. */
@Composable
private fun Corners() {
    val frame = LocalFrame.current
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val d = 40.dp.toPx()
        // Four small shapes. One shape around the whole page would be redrawn at the size of the screen.
        val corners = listOf(0f to 0f, size.width to 0f, size.width to size.height, 0f to size.height).mapIndexed { i, (x, y) ->
            Path().apply { moveTo(x, y); arcTo(Rect(Offset(if (x == 0f) 0f else x - d, if (y == 0f) 0f else y - d), Size(d, d)), 180f + 90f * i, 90f, false); close() }
        }
        onDrawBehind { corners.forEach { drawPath(it, frame.value) } }
    })
}

private val PULL = 110.dp

/** Follows a pull at the top of the page and fills up until letting go will reload. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Pull(browser: Browser, modifier: Modifier) {
    val shown by remember { derivedStateOf { browser.pull > 0f } }
    if (!shown) return
    val enough = with(LocalDensity.current) { PULL.toPx() }
    Surface(modifier.size(52.dp).graphicsLayer { val t = (browser.pull / enough).coerceAtMost(1.3f); translationY = t * 64.dp.toPx() - 40.dp.toPx(); alpha = t.coerceAtMost(1f) }, CircleShape, MaterialTheme.colorScheme.primaryContainer) {
        LoadingIndicator({ (browser.pull / enough).coerceIn(0f, 1f) }, Modifier.padding(6.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** A thin line along the top of the page. It never runs backwards, and fills up before it fades. */
@Composable
private fun Loading(tab: Tab) {
    val loading by remember(tab) { derivedStateOf { tab.progress < 1f } }
    val at = remember(tab) { Animatable(0f) }
    val seen = remember(tab) { Animatable(0f) }
    LaunchedEffect(tab, loading) {
        if (loading) {
            at.snapTo(0f); seen.snapTo(1f)
            snapshotFlow { tab.progress }.collectLatest { if (it < 1f) at.animateTo(maxOf(at.value, it), tween(400, easing = FastOutSlowInEasing)) }
        } else if (seen.value > 0f) { at.animateTo(1f, tween(160)); seen.animateTo(0f, tween(220)) }
    }
    val there by remember(tab) { derivedStateOf { seen.value > 0f } }
    val color = MaterialTheme.colorScheme.primary
    if (there) Canvas(Modifier.fillMaxWidth().height(3.dp)) { drawRoundRect(color, size = Size(size.width * at.value, size.height), cornerRadius = CornerRadius(size.height / 2), alpha = seen.value) }
}

/** A light stand-in for the tab being swiped to; the real page appears when the swipe lands. */
@Composable
private fun Neighbour(browser: Browser, step: Int, modifier: Modifier) {
    val id = Tabs.neighbour(browser.tabs.map { it.info }, browser.space, browser.current?.id, step)?.id ?: return
    val info = browser.tabs.firstOrNull { it.id == id }?.info ?: return
    Surface(modifier.fillMaxSize(), shape = Card, color = MaterialTheme.colorScheme.surface) {
        val preview = browser.previews[id].takeIf { !info.private }
        if (preview != null) Preview(info.url, preview, browser.icons, Modifier.fillMaxSize(), 64.dp) else Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            TabIcon(info, browser.icons, 64.dp)
            Text(if (info.private) "Private tab" else info.title.ifEmpty { Urls.host(info.url) }, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Start(browser: Browser, onType: () -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.Bottom) {
    Row(Modifier.enter(0).fillMaxWidth().padding(start = 6.dp, bottom = 18.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(remember { greeting(java.time.LocalTime.now().hour) }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(browser.spaceOf().name, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (browser.spaces.size > 1) Row(Modifier.horizontalScroll(rememberScrollState())) {
            browser.spaces.forEach { s ->
                val on = s.id == browser.space
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Tab) { browser.switchSpace(s.id, home = true) }.semantics { contentDescription = s.name; selected = on }, Alignment.Center) { Dot(swatch(s.color), on, MaterialTheme.colorScheme.onBackground) }
            }
        }
    }
    val open = browser.list()
    if (open.isNotEmpty()) {
        Row(Modifier.enter(1).fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Header("Open tabs", Modifier.weight(1f))
            TidyButton(browser)
            if (open.any { !it.info.pinned }) TextButton({ browser.clearToday() }) { Text("Clear all") }
        }
        LazyRow(Modifier.enter(2).padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(open, { it.id }) { t ->
                val source = remember { MutableInteractionSource() }
                Surface({ browser.select(t) }, Modifier.animateItem().size(132.dp, 176.dp).swipeAway(Orientation.Vertical) { browser.dismiss(listOf(t)) }, shape = morph(source, 24.dp, 12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, interactionSource = source) {
                    Column {
                        if (t.info.private) Veil(Modifier.fillMaxWidth().weight(1f)) else Preview(t.info.url, browser.previews[t.id], browser.icons, Modifier.fillMaxWidth().weight(1f), 44.dp)
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            TabIcon(t.info, browser.icons, 18.dp)
                            Text(if (t.info.private) "Private tab" else t.info.title.ifEmpty { Urls.host(t.info.url) }, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.info.pinned) Icon(Glyphs.Pin, "Pinned", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    val recent = remember(browser.visits, browser.space, open.size) { browser.recent().filter { v -> open.none { Urls.host(it.info.url) == Urls.host(v.url) } } }
    if (recent.isNotEmpty()) Column(Modifier.enter(3).padding(bottom = 16.dp)) {
        Header("Jump back in", Modifier.padding(start = 6.dp, bottom = 4.dp))
        recent.forEach { v ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { browser.open(v.url) }.padding(horizontal = 8.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                SiteIcon(v.url, browser.icons)
                Text(v.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Urls.host(v.url), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
    Box(Modifier.enter(4)) { FavoriteGrid(browser) {} }
    Surface(onType, Modifier.enter(5).fillMaxWidth().padding(top = 20.dp, bottom = 14.dp).height(60.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Search or enter address", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton({ browser.startPrivate() }) { Icon(Glyphs.Hidden, "Private tab", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private fun greeting(hour: Int) = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

@Composable
fun FavoriteGrid(browser: Browser, space: String = browser.space, onOpen: () -> Unit) {
    val all = browser.favorites[space].orEmpty()
    if (all.isEmpty()) return
    var expanded by remember(space) { mutableStateOf(false) }
    val shown = if (expanded || all.size <= 12) all else all.take(12)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (shown.size > 12) LazyVerticalGrid(GridCells.Fixed(4), Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown) { FavoriteTile(browser, space, it, Modifier, onOpen) }
        } else shown.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { FavoriteTile(browser, space, it, Modifier.weight(1f), onOpen) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (all.size > 12) TextButton({ expanded = !expanded }) { Text(if (expanded) "Show fewer" else "Show all ${all.size}") }
    }
}

@Composable
private fun FavoriteTile(browser: Browser, space: String, f: Favorite, modifier: Modifier, onOpen: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    var editing by remember { mutableStateOf(false) }
    if (editing) FavoriteDialog(browser, space, f) { editing = false }
    val shape = morph(source, 24.dp, 12.dp)
    Surface(modifier.clip(shape).combinedClickable(source, androidx.compose.foundation.LocalIndication.current, onLongClickLabel = "Edit", onLongClick = { editing = true }) { browser.openFavorite(f); onOpen() }, shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SiteIcon(f.url, browser.icons, 34.dp)
            Text(f.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Everything within thumb reach: tap to type, drag sideways for tabs, drag up for the overview. */
@Composable
private fun Dock(
    browser: Browser, tab: Tab?, onRoom: (Float) -> Unit, onType: () -> Unit, onMenu: () -> Unit, onTabs: () -> Unit,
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
    val glass = LocalGlass.current
    if (glass != null) { GlassDock(glass, browser, tab, gestures, onRoom, onType, onMenu, onTabs); return }
    val ink = MaterialTheme.colorScheme.onBackground
    Row(Modifier.enter(5).fillMaxWidth().then(gestures).height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (tab == null) { Spacer(Modifier.weight(1f)) } else {
            IconButton({ browser.back() }, enabled = tab.canGoBack || tab.opener != null) { Icon(Icons.AutoMirrored.Default.ArrowBack, "Back") }
            Surface(onType, Modifier.weight(1f).height(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.padding(start = 10.dp, end = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (tab.secure || tab.progress < 1f) TabIcon(tab.info, browser.icons, 24.dp) else Icon(Icons.Default.Warning, "Not secure", tint = MaterialTheme.colorScheme.error)
                    Text(Urls.host(tab.info.url).ifEmpty { tab.info.title }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (tab.changes > 0) Chip("${tab.changes} new", "${tab.changes} new since your last visit. Show next") { browser.nextChange(tab) }
                    if (tab.offered && tab.language != null && !tab.translated) Chip("Translate", "Translate this page") { browser.translate(tab) }
                    HdrButton(browser, tab)
                }
            }
        }
        IconButton(onTabs) { Box(Modifier.semantics { contentDescription = "Tabs" }) { TabsGlyph(ink) } }
        IconButton(onMenu) { Icon(Icons.Default.MoreVert, if (tab == null) "Menu" else "Page menu") }
    }
}

/**
 * The same dock as three drops of glass over the page. Reading on makes the side ones flow into the middle one, which shrinks out of the way;
 * scrolling back up or tapping it lets them out again.
 */
@Composable
private fun GlassDock(glass: GlassStyle, browser: Browser, tab: Tab?, gestures: Modifier, onRoom: (Float) -> Unit, onType: () -> Unit, onMenu: () -> Unit, onTabs: () -> Unit) {
    val touch = rememberTouch()
    val small = browser.small && tab != null && tab.progress == 1f
    val flow = remember { Animatable(0f) }
    LaunchedEffect(small) { flow.animateTo(if (small) 1f else 0f, spring(0.82f, 330f, 0.001f)) }
    // Told once each way: every change makes the engine place the page's own fixed bars again.
    LaunchedEffect(Unit) { snapshotFlow { if (flow.value > 0.5f) 1f else 0f }.collect { onRoom(it) } }
    LaunchedEffect(tab?.id, tab?.info?.url) { browser.small = false }
    val rest by remember { derivedStateOf { flow.value > 0.5f } }
    val ink = MaterialTheme.colorScheme.onSurface
    val away = Modifier.graphicsLayer { alpha = (1 - flow.value * 2.2f).coerceIn(0f, 1f); val k = 1 - flow.value.coerceIn(0f, 1f) * 0.5f; scaleX = k; scaleY = k }
    Box(
        Modifier.enter(5).fillMaxWidth().then(gestures).follow(touch).height(BAR).glass(glass, MaterialTheme.colorScheme.surface, touch, melt = { val f = flow.value.coerceIn(0f, 1f); 4 * f * (1 - f) * 26f }) { s ->
            val f = flow.value
            fun mix(a: Float, b: Float) = a + (b - a) * f
            fun drop(l: Float, w: Float, h: Float, y: Float) = RoundRect(Rect(l, y - h / 2, l + w, y + h / 2), CornerRadius(h / 2))
            val edge = 10.dp.toPx(); val big = 48.dp.toPx(); val gap = 8.dp.toPx(); val mid = s.width / 2
            val y = mix(s.height / 2, s.height / 2 + 11.dp.toPx())
            val h = mix(big, 32.dp.toPx())
            // Shrinks as it is swallowed, so it ends inside the middle drop.
            val left = drop(mix(edge, mid - 60.dp.toPx()), mix(big, 20.dp.toPx()), mix(big, 20.dp.toPx()), y)
            val right = drop(mix(s.width - edge - big * 2, mid + 30.dp.toPx()), mix(big * 2, 30.dp.toPx()), mix(big, 20.dp.toPx()), y)
            val half = 92.dp.toPx()
            val a = mix(edge + big + gap, mid - half); val b = mix(s.width - edge - big * 2 - gap, mid + half)
            if (tab == null) listOf(right) else listOf(drop(a, b - a, h, y), left, right)
        },
    ) {
        if (tab != null) {
            Row(
                Modifier.fillMaxWidth().height(BAR).padding(start = 66.dp, end = 114.dp).graphicsLayer { translationX = flow.value * 24.dp.toPx(); translationY = flow.value * 11.dp.toPx(); val k = 1 - flow.value * 0.14f; scaleX = k; scaleY = k }
                    .clip(CircleShape).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClickLabel = if (rest) "Show the bar" else "Search or type an address") { if (rest) browser.small = false else onType() }.padding(horizontal = 10.dp),
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                if (tab.secure || tab.progress < 1f) TabIcon(tab.info, browser.icons, 22.dp) else Icon(Icons.Default.Warning, "Not secure", tint = MaterialTheme.colorScheme.error)
                Text(Urls.host(tab.info.url).removePrefix("www.").ifEmpty { tab.info.title }, Modifier.weight(1f, false), color = ink, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!rest) {
                    if (tab.changes > 0) Chip("${tab.changes} new", "${tab.changes} new since your last visit. Show next") { browser.nextChange(tab) }
                    if (tab.offered && tab.language != null && !tab.translated) Chip("Translate", "Translate this page") { browser.translate(tab) }
                    HdrButton(browser, tab)
                }
            }
            if (!rest) Box(Modifier.align(Alignment.CenterStart).padding(start = 10.dp).then(away)) { CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) { IconButton({ browser.back() }, enabled = tab.canGoBack || tab.opener != null) { Icon(Icons.AutoMirrored.Default.ArrowBack, "Back") } } }
        }
        if (!rest) Row(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).then(away)) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
                IconButton(onTabs) { Box(Modifier.semantics { contentDescription = "Tabs" }) { TabsGlyph(ink) } }
                IconButton(onMenu) { Icon(Icons.Default.MoreVert, if (tab == null) "Menu" else "Page menu") }
            }
        }
    }
}

/** Appears once the page has a video the native player can open. It always plays inside the browser. */
@Composable
private fun HdrButton(browser: Browser, tab: Tab) {
    // Says HDR only when the page's own stream does. YouTube doesn't tell until the player asks.
    if (tab.video != null || HdrSite.forUrl(tab.info.url) != null) Chip(if (tab.video?.hdr == true) "HDR" else "Play", "Open in the player") { browser.playHdr(tab) }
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
    val glass = LocalGlass.current
    Pane(modifier.navigationBarsPadding().padding(bottom = 72.dp, start = 24.dp, end = 24.dp), 26f, MaterialTheme.colorScheme.onSurface) {
        val say = if (glass == null) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f, false).padding(start = 20.dp, end = if (undo == null) 20.dp else 4.dp).padding(vertical = 14.dp), color = say, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            if (undo != null) TextButton({ browser.notice = null; undo() }) { Text("Undo", color = say, fontWeight = FontWeight.Bold) }
        }
    }
}
