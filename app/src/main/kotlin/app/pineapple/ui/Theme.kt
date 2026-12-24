package app.pineapple.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** One hue per space. The frame carries it; everything else stays neutral so pages keep the attention. */
val SPACE_HUES = listOf(44f, 12f, 342f, 285f, 222f, 192f, 150f, 85f)
val SPACE_COLORS = listOf("Pineapple", "Coral", "Rose", "Grape", "Ocean", "Lagoon", "Palm", "Lime")

fun frameColor(space: Int, dark: Boolean): Color = SPACE_HUES[space.mod(SPACE_HUES.size)].let { if (dark) Color.hsl(it, 0.36f, 0.11f) else Color.hsl(it, 0.92f, 0.8f) }
fun swatch(space: Int): Color = Color.hsl(SPACE_HUES[space.mod(SPACE_HUES.size)], 0.72f, 0.56f)

/** The frame colour, animated between spaces. Read it while drawing so a change repaints without recomposing. */
val LocalFrame = staticCompositionLocalOf<State<Color>> { error("No theme") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PineappleTheme(space: Int, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val h = SPACE_HUES[space.mod(SPACE_HUES.size)]
    val scheme = remember(space, dark) {
        if (dark) darkColorScheme(
            primary = Color.hsl(h, 0.72f, 0.72f), onPrimary = Color.hsl(h, 0.6f, 0.12f), primaryContainer = Color.hsl(h, 0.42f, 0.24f), onPrimaryContainer = Color.hsl(h, 0.8f, 0.9f),
            secondaryContainer = Color.hsl(h, 0.24f, 0.22f), onSecondaryContainer = Color.hsl(h, 0.3f, 0.92f),
            background = Color.hsl(h, 0.36f, 0.11f), onBackground = Color(0xFFF1EFEC), surface = Color.hsl(h, 0.24f, 0.13f), onSurface = Color(0xFFF1EFEC),
            surfaceContainerLow = Color.hsl(h, 0.18f, 0.18f), surfaceContainer = Color.hsl(h, 0.18f, 0.18f), surfaceContainerHigh = Color.hsl(h, 0.16f, 0.22f), surfaceContainerHighest = Color.hsl(h, 0.15f, 0.27f),
            onSurfaceVariant = Color.hsl(h, 0.12f, 0.72f), outlineVariant = Color.hsl(h, 0.14f, 0.28f), error = Color(0xFFFF8F86),
        ) else lightColorScheme(
            primary = Color.hsl(h, 0.75f, 0.27f), onPrimary = Color.White, primaryContainer = Color.hsl(h, 0.9f, 0.76f), onPrimaryContainer = Color.hsl(h, 0.8f, 0.14f),
            secondaryContainer = Color.hsl(h, 0.45f, 0.88f), onSecondaryContainer = Color.hsl(h, 0.6f, 0.16f),
            background = Color.hsl(h, 0.92f, 0.8f), onBackground = Color.hsl(h, 0.35f, 0.11f), surface = Color.hsl(h, 0.55f, 0.94f), onSurface = Color.hsl(h, 0.35f, 0.11f),
            surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color.hsl(h, 0.4f, 0.91f), surfaceContainerHighest = Color.hsl(h, 0.35f, 0.87f),
            onSurfaceVariant = Color.hsl(h, 0.22f, 0.32f), outlineVariant = Color.hsl(h, 0.3f, 0.84f), error = Color(0xFFB3261E),
        )
    }
    val frame = animateColorAsState(frameColor(space, dark), label = "frame")
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
    ) { CompositionLocalProvider(LocalFrame provides frame, LocalContentColor provides scheme.onBackground, content = content) }
}
