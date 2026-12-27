package app.pineapple.hdr

import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.SideEffect
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pineapple.ui.FilledIconButton
import app.pineapple.ui.Glyphs
import app.pineapple.Transfers
import app.pineapple.ui.Group
import app.pineapple.ui.Header
import app.pineapple.ui.IconButton
import app.pineapple.ui.Line
import app.pineapple.ui.PineappleTheme
import app.pineapple.ui.appear

/** What is open beside the video. */
internal sealed interface Panel {
    data object More : Panel
    data object Captions : Panel
    data object Sound : Panel
    data object Details : Panel
    data object Speed : Panel
    data object Quality : Panel
    data object Finding : Panel
    class Save(val choices: List<Choice>) : Panel
    class Failed(val reason: String) : Panel
}

/** A passing message, with a level when something is being adjusted. */
internal class Hint(val text: String, val icon: ImageVector? = null, val level: Float? = null)

@Composable
internal fun PlayerTheme(space: Int = 0, private: Boolean = false, content: @Composable () -> Unit) = PineappleTheme(space, dark = true, private = private) { MaterialTheme(app.pineapple.ui.playerScheme(space, private), content = content) }

private val Shade = Color.Black.copy(alpha = 0.72f)

@Composable
internal fun HintPill(h: Hint, modifier: Modifier) = Surface(modifier.safeDrawingPadding().padding(top = 16.dp), CircleShape, Color.Black.copy(alpha = 0.75f), Color.White) {
    Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (h.icon != null) Icon(h.icon, null, Modifier.size(20.dp))
        if (h.level != null) LinearProgressIndicator({ h.level }, Modifier.width(120.dp))
        Text(h.text, style = MaterialTheme.typography.labelLarge)
    }
}

/** What the row under the video shows and does. */
internal class Bar(val speed: String, val quality: String?, val captions: Boolean, val fill: Boolean, val open: Panel?, val onOpen: (Panel) -> Unit, val onFill: () -> Unit, val onTurn: () -> Unit, val onWindow: () -> Unit, val onLock: () -> Unit)

/** Title above, play in the middle, everything else in one row under the thumb. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.Controls(
    title: String, badge: String, playing: Boolean, waiting: Boolean, position: Long, length: Long, buffered: Long,
    onClose: () -> Unit, onPlay: () -> Unit, onJump: (Long) -> Unit, onSeek: (Long) -> Unit, onScrub: () -> Unit, onDownload: (() -> Unit)?, onMore: () -> Unit, bar: Bar,
) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Shade, Color.Transparent))).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Glyphs.Close, "Close player", tint = Color.White) }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            if (badge.isNotBlank()) Text(badge.trim(), color = MaterialTheme.colorScheme.tertiary, maxLines = 1, style = MaterialTheme.typography.labelLarge)
        }
        if (onDownload != null) IconButton(onDownload) { val p = Transfers.running.firstOrNull()?.share?.takeIf { it >= 0 }; if (p == null) Icon(Glyphs.Download, "Download", tint = Color.White) else Text("${(p * 100).toInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium) }
        IconButton(onMore) { Icon(Glyphs.Settings, "Player settings", tint = Color.White) }
    }
    Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        val s = MaterialTheme.colorScheme
        Key({ onJump(-10_000) }, "Back 10 seconds", 68.dp, 64.dp, 32.dp, s.secondaryContainer) { Text("−10", color = s.onSecondaryContainer, style = MaterialTheme.typography.titleMedium) }
        // Square while it plays, round while it waits for you.
        Key(onPlay, if (playing) "Pause" else "Play", 104.dp, 84.dp, if (playing) 28.dp else 42.dp, s.primary) {
            if (waiting) LoadingIndicator(color = s.onPrimary) else Icon(if (playing) Glyphs.Paused else Glyphs.Playing, null, Modifier.size(34.dp), tint = s.onPrimary)
        }
        Key({ onJump(10_000) }, "Ahead 10 seconds", 68.dp, 64.dp, 32.dp, s.secondaryContainer) { Text("+10", color = s.onSecondaryContainer, style = MaterialTheme.typography.titleMedium) }
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Shade))).safeDrawingPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
        if (length > 0) {
            // The video moves once, when the finger lifts. Seeking all the way along would start and drop a download at every step.
            var held by remember { mutableStateOf<Float?>(null) }
            val at = (held ?: position.toFloat()).coerceIn(0f, length.toFloat())
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(clock(at.toLong()), color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text(clock(length), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
            }
            val state = remember(length) { SliderState(at / length) }
            SideEffect { state.value = at / length }
            Slider(state, { held = it * length; onScrub() }, Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = "Position. ${clock(buffered)} loaded" }, onValueChangeFinished = { held?.let { onSeek(it.toLong()) }; held = null },
                thumb = { Box(Modifier.size(5.dp, 26.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) },
                track = { SeekTrack(at / length, buffered.toFloat() / length, playing && !waiting && held == null) })
        } else Text("Live", color = Color.White, style = MaterialTheme.typography.labelLarge)
        ToolRow(bar)
    }
}

@Composable
private fun ToolRow(b: Bar) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Tool("Speed", b.open == Panel.Speed || b.speed != "1x", { b.onOpen(Panel.Speed) }, text = b.speed)
    if (b.quality != null) Tool("Quality", b.open == Panel.Quality, { b.onOpen(Panel.Quality) }, text = b.quality)
    Tool("Captions", b.open == Panel.Captions || b.captions, { b.onOpen(Panel.Captions) }, Glyphs.Captions)
    Tool("Sound", b.open == Panel.Sound, { b.onOpen(Panel.Sound) }, Glyphs.Volume)
    Tool(if (b.fill) "Fit to screen" else "Fill screen", b.fill, b.onFill, if (b.fill) Glyphs.Shrink else Glyphs.Expand)
    Tool("Turn the screen", false, b.onTurn, Glyphs.Turn)
    Tool("Floating window", false, b.onWindow, Glyphs.Window)
    Tool("Lock controls", false, b.onLock, Glyphs.Unlock)
}

/** Round at rest, squarer and in color while it is on. */
@Composable
private fun Tool(name: String, on: Boolean, onClick: () -> Unit, icon: ImageVector? = null, text: String? = null) {
    val s = MaterialTheme.colorScheme; val source = remember { MutableInteractionSource() }
    val shape = app.pineapple.ui.morph(source, 24.dp, 14.dp, on); val ink = if (on) s.onTertiaryContainer else Color.White
    Box(Modifier.height(48.dp).widthIn(min = 52.dp).clip(shape).background(if (on) s.tertiaryContainer else s.surfaceContainerHigh.copy(alpha = 0.72f)).clickable(source, androidx.compose.foundation.LocalIndication.current, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).semantics { contentDescription = if (text == null) name else "$name, $text"; selected = on }.padding(horizontal = 14.dp), Alignment.Center) {
        if (text != null) Text(text, Modifier.clearAndSetSemantics {}, color = ink, maxLines = 1, style = MaterialTheme.typography.labelLarge) else Icon(icon!!, null, Modifier.size(21.dp), tint = ink)
    }
}

/** A large control that widens and squares off under the finger. It can be let go or pressed again at any moment. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Key(onClick: () -> Unit, name: String, width: Dp, height: Dp, corner: Dp, color: Color, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState(); val spring = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val round by animateDpAsState(if (pressed) 18.dp else corner, spring, label = "corner"); val wide by animateDpAsState(if (pressed) width + 14.dp else width, spring, label = "width")
    Box(Modifier.size(wide.coerceAtLeast(48.dp), height).clip(RoundedCornerShape(round.coerceAtLeast(0.dp))).background(color).clickable(source, androidx.compose.foundation.LocalIndication.current, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).semantics { contentDescription = name }, Alignment.Center) { content() }
}

/** Played is a wave that runs while the video does and lies flat when it rests; loaded and the rest are straight. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SeekTrack(played: Float, loaded: Float, moving: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val swell = animateFloatAsState(if (moving) 1f else 0f, MaterialTheme.motionScheme.slowEffectsSpec(), label = "swell")
    // Runs only while it is seen to move, and is read only while drawing.
    val run = if (moving) rememberInfiniteTransition(label = "wave").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "run") else null
    val path = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val thick = 4.dp.toPx(); val mid = size.height / 2; val gap = 7.dp.toPx(); val x = size.width * played.coerceIn(0f, 1f)
        fun line(from: Float, to: Float, alpha: Float) { if (to > from) drawLine(Color.White.copy(alpha = alpha), Offset(from, mid), Offset(to, mid), thick, StrokeCap.Round) }
        line(x + gap, size.width, 0.26f); line(x + gap, size.width * loaded.coerceIn(0f, 1f), 0.34f)
        val end = x - gap; if (end <= 0f) return@Canvas
        val high = 3.dp.toPx() * swell.value; val long = 32.dp.toPx(); val shift = (run?.value ?: 0f) * 2f * PI.toFloat()
        path.rewind(); path.moveTo(0f, mid + high * sin(-shift))
        var at = 0f; while (at < end) { at = minOf(at + 3.dp.toPx(), end); path.lineTo(at, mid + high * sin(at / long * 2f * PI.toFloat() - shift)) }
        drawPath(path, color, style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Beside the video when there is room, else a sheet from below, within reach of the thumb. */
@Composable
internal fun BoxScope.SidePanel(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().clickable(null, null, onClick = onClose))
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val beside = maxWidth >= 600.dp; val tall = maxHeight
        Surface(
            (if (beside) Modifier.align(Alignment.CenterEnd).safeDrawingPadding().padding(12.dp).width(360.dp) else Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = tall * 0.64f)).appear().clickable(null, null) {},
            color = MaterialTheme.colorScheme.background, shape = if (beside) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) { Column(Modifier.verticalScroll(rememberScrollState()).then(if (beside) Modifier else Modifier.navigationBarsPadding()).padding(16.dp), Arrangement.spacedBy(20.dp), content = content) }
    }
}

@Composable
internal fun <T> Chips(title: String, all: List<T>, now: T?, label: (T) -> String, onPick: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Header(title)
    ChipRow(all, now, label, onPick)
}

/** A section of its own in the player's panel: title, card, choices, all on the same lines as the other sections. */
@Composable
internal fun <T> ChipGroup(title: String, all: List<T>, now: T?, label: (T) -> String, onPick: (T) -> Unit) = Group(title) { Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) { ChipRow(all, now, label, onPick) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(all: List<T>, now: T?, label: (T) -> String, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { FilterChip(it == now, { onPick(it) }, { Text(label(it)) }, Modifier.heightIn(min = 40.dp), shape = androidx.compose.foundation.shape.CircleShape, border = null,
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary)) } }

/** Every quality the video can be saved in. */
@Composable
internal fun ColumnScope.SaveOptions(choices: List<Choice>, onPick: (Choice) -> Unit) = Group("Download", "Saved to Downloads, in the original quality. Keep to videos you have the right to save.") {
    choices.forEach { c -> Line(c.label, onClick = { onPick(c) }) }
}

/** The controls over nothing, for the screenshot tests. */
@Composable
internal fun PlayerPreview(open: Panel?) = Box(Modifier.fillMaxSize()) {
    val bar = Bar("1x", "Auto", false, false, open, {}, {}, {}, {}, {})
    Controls("COSTA RICA IN 4K 60fps HDR", "HDR10  2160p", true, false, 83_000, 313_000, 120_000, {}, {}, {}, {}, {}, {}, {}, bar)
    val o = androidx.compose.runtime.remember { sampleOptions() }
    val act = object : Actions {}
    if (open != null) SidePanel({}) {
        when (open) { is Panel.Save -> SaveOptions(open.choices) {}; Panel.Captions -> CaptionOptions(o, act); Panel.Sound -> SoundOptions(o, act); Panel.Details -> Details(o, act); Panel.Speed -> SpeedOptions(o); Panel.Quality -> QualityOptions(o, act); else -> MainOptions(o, Abilities(softer = true, skips = true, hdr = true), act) }
    } else HintPill(Hint("64%", Glyphs.Sun, 0.64f), Modifier.align(Alignment.TopCenter))
}
