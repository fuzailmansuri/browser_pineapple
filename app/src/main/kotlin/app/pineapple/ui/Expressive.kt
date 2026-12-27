package app.pineapple.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Material 3 Expressive building blocks: controls change shape under the finger, lists are split into segments.

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    androidx.compose.material3.IconButton(onClick, IconButtonDefaults.shapes(), modifier, enabled, content = content)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FilledIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    androidx.compose.material3.FilledIconButton(onClick, IconButtonDefaults.shapes(), modifier, enabled, content = content)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, colors: ButtonColors = ButtonDefaults.buttonColors(), content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.Button(onClick, ButtonDefaults.shapes(), modifier, colors = colors, content = content)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(onClick, ButtonDefaults.shapes(), modifier, content = content)

/** Corners that spring from [rest] to [active] while pressed or selected. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun morph(source: InteractionSource, rest: Dp, active: Dp, on: Boolean = false): Shape {
    val pressed by source.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed || on) active else rest, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
    return RoundedCornerShape(corner.coerceAtLeast(0.dp))
}

val LocalInGroup = staticCompositionLocalOf { false }

/** A round shape a little inside the edges, which moves nothing that lies in it. */
private val Inside = object : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) = with(density) {
        val e = 5.dp.toPx(); androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(e, e, size.width - e, size.height - e, androidx.compose.ui.geometry.CornerRadius(13.dp.toPx()))) }
}

/** One piece of a [Group]. */
@Composable
fun Segment(source: MutableInteractionSource = remember { MutableInteractionSource() }, action: Modifier = Modifier, on: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(
    // the group is the card; what is chosen or pressed rounds itself inside it
    (if (on) Inside else morph(source, 0.dp, 16.dp)).let { Modifier.fillMaxWidth().clip(it).then(if (on) Modifier.card(it, true) else Modifier).then(action) },
    content = {
        // What is chosen lies on the accent, so everything on it takes the color made for that ground.
        if (!on) content() else { val s = MaterialTheme.colorScheme; val ink = s.onTertiaryContainer
            MaterialTheme(s.copy(onSurface = ink, onSurfaceVariant = ink.copy(alpha = 0.8f), primary = ink)) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) { content() } } }
    },
)

@Composable
fun Modifier.tap(source: MutableInteractionSource, onClick: () -> Unit) = clickable(source, LocalIndication.current, onClick = onClick)

/** A quiet round place for a letter or a symbol. */
@Composable
fun Badge(size: Dp = 40.dp, content: @Composable () -> Unit) = Box(Modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) { content() }

/** The symbol in front of a row. */
@Composable
fun Mark(icon: androidx.compose.ui.graphics.vector.ImageVector) = androidx.compose.material3.Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)

/** Quiet when it is off, the color of the app when it is on, and the thumb keeps its size. */
@Composable
fun Switch(on: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val s = MaterialTheme.colorScheme; val white = androidx.compose.ui.graphics.Color.White
    androidx.compose.material3.Switch(on, onChange, modifier, { Box(Modifier) }, enabled, androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = s.onPrimary, checkedTrackColor = s.primary, checkedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
        uncheckedThumbColor = white, uncheckedTrackColor = s.onSurfaceVariant.copy(alpha = 0.32f), uncheckedBorderColor = androidx.compose.ui.graphics.Color.Transparent))
}
