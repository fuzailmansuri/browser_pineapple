package app.pineapple.ui

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.annotation.RequiresApi
import android.os.Build
import android.content.Context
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

/** A space with this colour follows the phone's wallpaper (Material You). */
const val WALLPAPER = 8
val hasWallpaperColors = Build.VERSION.SDK_INT >= 31

@Composable
fun swatch(space: Int): Color = if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) dynamicLightColorScheme(LocalContext.current).primary else Color.hsl(SPACE_HUES[space.mod(SPACE_HUES.size)], 0.72f, 0.56f)

/** Material You colours, arranged so the frame is the strongest surface, as in the built-in colours. */
@RequiresApi(31)
private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context).let { it.copy(background = it.surfaceContainer, onBackground = it.onSurface, surface = it.surfaceContainerLow, surfaceContainerLow = it.surfaceContainerHigh, surfaceContainer = it.surfaceContainerHigh, surfaceContainerHigh = it.surfaceContainerHighest) }
    else dynamicLightColorScheme(context).let { it.copy(background = it.primaryContainer, onBackground = it.onPrimaryContainer, surface = it.surfaceContainer, surfaceContainerLow = it.surfaceContainerLowest, surfaceContainer = it.surfaceContainerLowest, primaryContainer = it.secondaryContainer, onPrimaryContainer = it.onSecondaryContainer) }

/** The frame colour, animated between spaces. Read it while drawing so a change repaints without recomposing. */
val LocalFrame = staticCompositionLocalOf<State<Color>> { error("No theme") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PineappleTheme(space: Int, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val h = SPACE_HUES[space.mod(SPACE_HUES.size)]
    val t = (h + 70f) % 360f
    val context = LocalContext.current
    val configuration = LocalConfiguration.current // Changes when the wallpaper colours do.
    val scheme = remember(space, dark, configuration) {
        if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) wallpaperScheme(context, dark) else if (dark) darkColorScheme(
            secondary = Color.hsl(h, 0.35f, 0.75f), onSecondary = Color.hsl(h, 0.4f, 0.14f), tertiary = Color.hsl(t, 0.5f, 0.75f), onTertiary = Color.hsl(t, 0.5f, 0.12f),
            tertiaryContainer = Color.hsl(t, 0.35f, 0.24f), onTertiaryContainer = Color.hsl(t, 0.6f, 0.9f), outline = Color.hsl(h, 0.12f, 0.55f),
            primary = Color.hsl(h, 0.72f, 0.72f), onPrimary = Color.hsl(h, 0.6f, 0.12f), primaryContainer = Color.hsl(h, 0.42f, 0.24f), onPrimaryContainer = Color.hsl(h, 0.8f, 0.9f),
            secondaryContainer = Color.hsl(h, 0.24f, 0.22f), onSecondaryContainer = Color.hsl(h, 0.3f, 0.92f),
            background = Color.hsl(h, 0.36f, 0.11f), onBackground = Color(0xFFF1EFEC), surface = Color.hsl(h, 0.24f, 0.13f), onSurface = Color(0xFFF1EFEC),
            surfaceContainerLow = Color.hsl(h, 0.18f, 0.18f), surfaceContainer = Color.hsl(h, 0.18f, 0.18f), surfaceContainerHigh = Color.hsl(h, 0.16f, 0.22f), surfaceContainerHighest = Color.hsl(h, 0.15f, 0.27f),
            onSurfaceVariant = Color.hsl(h, 0.12f, 0.72f), outlineVariant = Color.hsl(h, 0.14f, 0.28f), error = Color(0xFFFF8F86),
        ) else lightColorScheme(
            secondary = Color.hsl(h, 0.35f, 0.32f), onSecondary = Color.White, tertiary = Color.hsl(t, 0.5f, 0.3f), onTertiary = Color.White,
            tertiaryContainer = Color.hsl(t, 0.65f, 0.86f), onTertiaryContainer = Color.hsl(t, 0.6f, 0.14f), outline = Color.hsl(h, 0.18f, 0.45f),
            primary = Color.hsl(h, 0.75f, 0.27f), onPrimary = Color.White, primaryContainer = Color.hsl(h, 0.9f, 0.76f), onPrimaryContainer = Color.hsl(h, 0.8f, 0.14f),
            secondaryContainer = Color.hsl(h, 0.45f, 0.88f), onSecondaryContainer = Color.hsl(h, 0.6f, 0.16f),
            background = Color.hsl(h, 0.92f, 0.8f), onBackground = Color.hsl(h, 0.35f, 0.11f), surface = Color.hsl(h, 0.55f, 0.94f), onSurface = Color.hsl(h, 0.35f, 0.11f),
            surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color.hsl(h, 0.4f, 0.91f), surfaceContainerHighest = Color.hsl(h, 0.35f, 0.87f),
            onSurfaceVariant = Color.hsl(h, 0.22f, 0.32f), outlineVariant = Color.hsl(h, 0.3f, 0.84f), error = Color(0xFFB3261E),
        )
    }
    val frame = animateColorAsState(scheme.background, label = "frame")
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
    ) { CompositionLocalProvider(LocalFrame provides frame, LocalContentColor provides scheme.onBackground, content = content) }
}
