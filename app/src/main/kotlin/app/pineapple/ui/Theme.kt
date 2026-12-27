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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Light or dark, or whatever the phone is set to. */
enum class Hour(val label: String) { PHONE("Same as phone"), LIGHT("Light"), DARK("Dark") }

/** Phones before Android 12 can't be told per app, so there our own screens follow this. */
internal var hour by androidx.compose.runtime.mutableStateOf(Hour.PHONE)

fun night(context: Context) = when (hour) { Hour.LIGHT -> false; Hour.DARK -> true; Hour.PHONE -> context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES }

/** One hue per space. The frame carries it; everything else stays neutral so pages keep the attention. */
val SPACE_HUES = listOf(214f, 12f, 342f, 285f, 222f, 192f, 150f, 85f)
val SPACE_COLORS = listOf("Sky", "Coral", "Rose", "Grape", "Ocean", "Lagoon", "Palm", "Lime")

/** A space with this colour follows the phone's wallpaper (Material You). */
const val WALLPAPER = 8
val hasWallpaperColors = Build.VERSION.SDK_INT >= 31

private fun hue(space: Int) = if (space == OWN) 44f else SPACE_HUES[space.mod(SPACE_HUES.size)]
/** In the order they are offered. */
val COLOR_CHOICES = listOf(SKY, OWN) + SPACE_HUES.indices.drop(1) + if (hasWallpaperColors) listOf(WALLPAPER) else emptyList()
fun colorName(space: Int) = when (space) { OWN -> "Pineapple"; WALLPAPER -> "From your wallpaper"; else -> SPACE_COLORS[space.mod(SPACE_COLORS.size)] }

/** The look everything starts with: the sky itself, with frosted cards over it. After Antigravity's (antigravity.google). */
const val SKY = 0
/** The app's own color. */
const val OWN = 9
private val Ink = Color(0xFF121317); private val Deep = Color(0xFF0F173A)
internal val SkyDay = lightColorScheme(
    primary = Ink, onPrimary = Color.White, primaryContainer = Color(0xFFBBE2FF), onPrimaryContainer = Deep,
    secondary = Color(0xFF1F5FD0), onSecondary = Color.White, secondaryContainer = Color(0xFFCFE6FF), onSecondaryContainer = Deep,
    tertiary = Color(0xFF1F5FD0), onTertiary = Color.White, tertiaryContainer = Color(0xFFCDE9FF), onTertiaryContainer = Deep,
    background = Color(0xFFA6D8FE), onBackground = Ink, surface = Color(0xFFDDF0FF), onSurface = Ink,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5FBFF), surfaceContainer = Color(0xFFF5FBFF), surfaceContainerHigh = Color(0xFFE3F1FF), surfaceContainerHighest = Color(0xFFCFE4FA),
    onSurfaceVariant = Color(0xFF2B3A55), outline = Color(0xFF45566F), outlineVariant = Color(0xFFBBD5EE), error = Color(0xFFB3261E), errorContainer = Color(0xFFFFE1DE), onErrorContainer = Color(0xFF5C0F0A),
)
internal val SkyNight = darkColorScheme(
    primary = Color(0xFFF8F9FC), onPrimary = Ink, primaryContainer = Color(0xFF214A8C), onPrimaryContainer = Color(0xFFDCEEFF),
    secondary = Color(0xFF8FC6FF), onSecondary = Deep, secondaryContainer = Color(0xFF1B3568), onSecondaryContainer = Color(0xFFDCEEFF),
    tertiary = Color(0xFF8FC6FF), onTertiary = Deep, tertiaryContainer = Color(0xFF1F447F), onTertiaryContainer = Color(0xFFDCEEFF),
    background = Color(0xFF071130), onBackground = Color(0xFFF2F7FF), surface = Color(0xFF0C1A42), onSurface = Color(0xFFF2F7FF),
    surfaceContainerLowest = Color(0xFF050B22), surfaceContainerLow = Color(0xFF162755), surfaceContainer = Color(0xFF162755), surfaceContainerHigh = Color(0xFF1D3166), surfaceContainerHighest = Color(0xFF294079),
    onSurfaceVariant = Color(0xFFC2D3EE), outline = Color(0xFF8DA3C8), outlineVariant = Color(0xFF2C4176), error = Color(0xFFFFA59D), errorContainer = Color(0xFF6B1F2A), onErrorContainer = Color(0xFFFFE1DE),
)

@Composable
fun swatch(space: Int): Color = if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) dynamicLightColorScheme(LocalContext.current).primary else if (space == SKY) Color(0xFF3186FF) else Color.hsl(hue(space), 0.72f, 0.56f)

/** Material You colours, arranged so the frame is the strongest surface, as in the built-in colours. */
@RequiresApi(31)
private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context).let { it.copy(background = it.surfaceContainer, onBackground = it.onSurface, surface = it.surfaceContainerLow, surfaceContainerLow = it.surfaceContainerHigh, surfaceContainer = it.surfaceContainerHigh, surfaceContainerHigh = it.surfaceContainerHighest) }
    else dynamicLightColorScheme(context).let { it.copy(background = it.primaryContainer, onBackground = it.onPrimaryContainer, surface = it.surfaceContainer, surfaceContainerLow = it.surfaceContainerLowest, surfaceContainer = it.surfaceContainerLowest, primaryContainer = it.secondaryContainer, onPrimaryContainer = it.onSecondaryContainer) }

/** The frame colour, animated between spaces. Read it while drawing so a change repaints without recomposing. */
val LocalFrame = staticCompositionLocalOf<State<Color>> { error("No theme") }

/** Private tabs look the same in every space and at any hour, so there is never a doubt. */
private val Night = darkColorScheme(
    primary = Color(0xFFB9A2FF), onPrimary = Color(0xFF1E1140), primaryContainer = Color(0xFF3B2A6E), onPrimaryContainer = Color(0xFFE7DEFF),
    secondary = Color(0xFFC8C2DC), onSecondary = Color(0xFF1D1A2A), secondaryContainer = Color(0xFF2C283D), onSecondaryContainer = Color(0xFFE9E4F8),
    tertiary = Color(0xFFFFB38A), onTertiary = Color(0xFF3A1500), tertiaryContainer = Color(0xFF332A52), onTertiaryContainer = Color(0xFFD8C9FF),
    background = Color(0xFF0D0B13), onBackground = Color(0xFFF0EDF7), surface = Color(0xFF13111C), onSurface = Color(0xFFF0EDF7),
    surfaceContainerLow = Color(0xFF1C1928), surfaceContainer = Color(0xFF1C1928), surfaceContainerHigh = Color(0xFF262235), surfaceContainerHighest = Color(0xFF302B42),
    onSurfaceVariant = Color(0xFFADA6C0), outline = Color(0xFF7F7894), outlineVariant = Color(0xFF353048), error = Color(0xFFFF8F86),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PineappleTheme(space: Int, dark: Boolean = when (hour) { Hour.LIGHT -> false; Hour.DARK -> true; Hour.PHONE -> isSystemInDarkTheme() }, private: Boolean = false, content: @Composable () -> Unit) {
    val h = hue(space)
    val t = (h + 70f) % 360f
    val context = LocalContext.current
    val configuration = LocalConfiguration.current // Changes when the wallpaper colours do.
    val scheme = remember(space, dark, private, configuration) {
        if (private) Night else if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) wallpaperScheme(context, dark) else if (space == SKY) (if (dark) SkyNight else SkyDay) else if (dark) darkColorScheme(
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
            surfaceContainerLow = Color.hsl(h, 0.9f, 0.975f), surfaceContainer = Color.hsl(h, 0.9f, 0.975f), surfaceContainerHigh = Color.hsl(h, 0.4f, 0.91f), surfaceContainerHighest = Color.hsl(h, 0.35f, 0.87f),
            onSurfaceVariant = Color.hsl(h, 0.22f, 0.32f), outlineVariant = Color.hsl(h, 0.3f, 0.84f), error = Color(0xFFB3261E),
        )
    }
    val frame = animateColorAsState(scheme.background, label = "frame")
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
    ) { CompositionLocalProvider(LocalFrame provides frame, androidx.compose.foundation.LocalIndication provides if (space == SKY && !private) Bloom() else Bloom(listOf(scheme.tertiary, scheme.secondary)), LocalContentColor provides scheme.onBackground, content = content) }
}
