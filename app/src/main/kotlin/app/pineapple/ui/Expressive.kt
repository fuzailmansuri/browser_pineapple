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

/** One piece of a [Group]. */
@Composable
fun Segment(source: MutableInteractionSource = remember { MutableInteractionSource() }, action: Modifier = Modifier, on: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(morph(source, 4.dp, 22.dp, on)).background(if (on) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow).then(action),
    content = content,
)

@Composable
fun Modifier.tap(source: MutableInteractionSource, onClick: () -> Unit) = clickable(source, LocalIndication.current, onClick = onClick)

/** A symbol on one of Material's shapes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Badge(size: Dp = 40.dp, content: @Composable () -> Unit) =
    Box(Modifier.size(size).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.tertiaryContainer), Alignment.Center) { content() }
