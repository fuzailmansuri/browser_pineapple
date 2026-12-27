package app.pineapple.hdr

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
    data object Finding : Panel
    class Save(val choices: List<Choice>) : Panel
    class Failed(val reason: String) : Panel
}

/** A passing message, with a level when something is being adjusted. */
internal class Hint(val text: String, val icon: ImageVector? = null, val level: Float? = null)

/** Black, white and grey, so nothing competes with the picture. */
@Composable
internal fun PlayerTheme(content: @Composable () -> Unit) = PineappleTheme(0, dark = true) {
    val line = Color(0xFF55555A); val hair = Color(0xFF343438)
    MaterialTheme(MaterialTheme.colorScheme.copy(
        primary = Color.White, onPrimary = Color.Black, primaryContainer = Color(0xFF3A3A3E), onPrimaryContainer = Color.White,
        secondary = Color.White, onSecondary = Color.Black, secondaryContainer = line, onSecondaryContainer = Color.White,
        background = Color(0xFF161618), surface = Color(0xFF1C1C1F), surfaceContainerLow = Color(0xFF252528), surfaceContainer = Color(0xFF252528),
        surfaceContainerHigh = Color(0xFF2E2E32), surfaceContainerHighest = Color(0xFF38383C), onSurfaceVariant = Color(0xFFB8B8BD), outline = Color(0xFF8A8A90), outlineVariant = hair,
    ), content = content)
}

private val Shade = Color.Black.copy(alpha = 0.72f)

@Composable
internal fun HintPill(h: Hint, modifier: Modifier) = Surface(modifier.safeDrawingPadding().padding(top = 16.dp), CircleShape, Color.Black.copy(alpha = 0.75f), Color.White) {
    Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (h.icon != null) Icon(h.icon, null, Modifier.size(20.dp))
        if (h.level != null) LinearProgressIndicator({ h.level }, Modifier.width(120.dp))
        Text(h.text, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.Controls(
    title: String, badge: String, playing: Boolean, waiting: Boolean, position: Long, length: Long, buffered: Long,
    onClose: () -> Unit, onPlay: () -> Unit, onJump: (Long) -> Unit, onSeek: (Long) -> Unit, onScrub: () -> Unit, onLock: () -> Unit, onWindow: () -> Unit, onDownload: (() -> Unit)?, onMore: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Shade, Color.Transparent))).safeDrawingPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Glyphs.Close, "Close player", tint = Color.White) }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(badge, color = MaterialTheme.colorScheme.primary, maxLines = 1, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelLarge)
        }
        if (onDownload != null) IconButton(onDownload) { val p = Transfers.running.firstOrNull()?.share?.takeIf { it >= 0 }; if (p == null) Icon(Glyphs.Download, "Download", tint = Color.White) else Text("${(p * 100).toInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium) }
        IconButton(onWindow) { Icon(Glyphs.Window, "Floating window", tint = Color.White) }
        IconButton(onLock) { Icon(Glyphs.Unlock, "Lock controls", tint = Color.White) }
        IconButton(onMore) { Icon(Glyphs.Settings, "Player settings", tint = Color.White) }
    }
    Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
        Jump("−10", "Back 10 seconds") { onJump(-10_000) }
        FilledIconButton(onPlay, Modifier.size(76.dp)) {
            if (waiting) LoadingIndicator(color = MaterialTheme.colorScheme.onPrimary) else Icon(if (playing) Glyphs.Paused else Glyphs.Playing, if (playing) "Pause" else "Play", Modifier.size(38.dp))
        }
        Jump("+10", "Ahead 10 seconds") { onJump(10_000) }
    }
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Shade))).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        if (length > 0) {
            // The video moves once, when the finger lifts. Seeking all the way along would start and drop a download at every step.
            var held by remember { mutableStateOf<Float?>(null) }
            val at = (held ?: position.toFloat()).coerceIn(0f, length.toFloat())
            Text(clock(at.toLong()), color = Color.White, style = MaterialTheme.typography.labelLarge)
            val state = remember(length) { SliderState(at / length) }
            SideEffect { state.value = at / length }
            Slider(state, { held = it * length; onScrub() }, Modifier.weight(1f).semantics { contentDescription = "Position. ${clock(buffered)} loaded" }, onValueChangeFinished = { held?.let { onSeek(it.toLong()) }; held = null },
                thumb = { Box(Modifier.size(16.dp).background(Color.White, CircleShape)) },
                track = { SeekTrack(at / length, buffered.toFloat() / length) })
            Text(clock(length), color = Color.White, style = MaterialTheme.typography.labelLarge)
        } else Text("Live", color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** One thin line: played in white, loaded in light grey, the rest dim. */
@Composable
private fun SeekTrack(played: Float, loaded: Float) = Canvas(Modifier.fillMaxWidth().height(4.dp)) {
    fun line(to: Float, alpha: Float) = drawRoundRect(Color.White.copy(alpha = alpha), size = Size(size.width * to.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
    line(1f, 0.25f); line(loaded, 0.3f); line(played, 1f)
}

@Composable
private fun Jump(label: String, description: String, onClick: () -> Unit) = Box(Modifier.size(56.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape).clickable(onClick = onClick).semantics { contentDescription = description }, Alignment.Center) {
    Text(label, color = Color.White, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun BoxScope.SidePanel(onClose: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().clickable(null, null, onClick = onClose))
    Surface(modifier.appear().fillMaxHeight().width(360.dp).clickable(null, null) {}, color = MaterialTheme.colorScheme.background, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(20.dp), content = content)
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
    Controls("COSTA RICA IN 4K 60fps HDR", "HDR10  2160p", true, false, 83_000, 313_000, 120_000, {}, {}, {}, {}, {}, {}, {}, {}, {})
    val o = androidx.compose.runtime.remember { sampleOptions() }
    val act = object : Actions {}
    if (open != null) SidePanel({}, Modifier.align(Alignment.CenterEnd)) {
        when (open) { is Panel.Save -> SaveOptions(open.choices) {}; Panel.Captions -> CaptionOptions(o, act); Panel.Sound -> SoundOptions(o, act); Panel.Details -> Details(o, act); else -> MainOptions(o, Abilities(softer = true, skips = true, hdr = true), act) }
    } else HintPill(Hint("64%", Glyphs.Sun, 0.64f), Modifier.align(Alignment.TopCenter))
}
