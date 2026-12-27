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
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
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
        val e = 4.dp.toPx(); androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(e, e, size.width - e, size.height - e, androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()))) }
}

/** One piece of a [Group]. */
@Composable
fun Segment(source: MutableInteractionSource = remember { MutableInteractionSource() }, action: Modifier = Modifier, on: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(
    // the group is the card; what is chosen or pressed rounds itself inside it
    (if (on) Inside else morph(source, 0.dp, 22.dp)).let { Modifier.fillMaxWidth().clip(it).then(if (on) Modifier.card(it, true) else Modifier).then(action) },
    content = content,
)

@Composable
fun Modifier.tap(source: MutableInteractionSource, onClick: () -> Unit) = clickable(source, LocalIndication.current, onClick = onClick)

/** A symbol on one of Material's shapes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Badge(size: Dp = 40.dp, light: androidx.compose.ui.graphics.Color? = null, content: @Composable () -> Unit) =
    Box(Modifier.size(size).clip(MaterialShapes.Cookie9Sided.toShape()).then(
        if (light == null) Modifier.background(MaterialTheme.colorScheme.tertiaryContainer)
        else Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(light, androidx.compose.ui.graphics.Color.White, 0.22f), light)))), Alignment.Center) { content() }

/** Deep enough for a white symbol to be read on. */
private val BADGES = listOf(0xFF2F7BFF, 0xFF7A54F0, 0xFF0E93B8, 0xFFDB4A86, 0xFFD9692B, 0xFF2B9A66).map { androidx.compose.ui.graphics.Color(it) }

/** A symbol on a light of its own. The same symbol always has the same color. Themes with a color of their own keep to it. */
@Composable
fun Mark(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val sky = MaterialTheme.colorScheme.sky
    Badge(light = if (sky) BADGES[Math.floorMod(icon.name.hashCode(), BADGES.size)] else null) {
        androidx.compose.material3.Icon(icon, null, Modifier.size(20.dp), tint = if (sky) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onTertiaryContainer) }
}
