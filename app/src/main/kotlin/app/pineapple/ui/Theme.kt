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
import androidx.compose.ui.unit.sp

/** Light or dark, or whatever the phone is set to. */
enum class Hour(val label: String) { PHONE("Same as phone"), LIGHT("Light"), DARK("Dark") }

/** Phones before Android 12 can't be told per app, so there our own screens follow this. */
internal var hour by androidx.compose.runtime.mutableStateOf(Hour.PHONE)

fun night(context: Context) = when (hour) { Hour.LIGHT -> false; Hour.DARK -> true; Hour.PHONE -> context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES }

/** One hue per space. The frame carries it; everything else stays neutral so pages keep the attention. */
val SPACE_HUES = listOf(214f, 12f, 342f, 285f, 222f, 192f, 150f, 85f)
val SPACE_COLORS = listOf("Pineapple", "Coral", "Rose", "Grape", "Ocean", "Lagoon", "Palm", "Lime")

/** A space with this colour follows the phone's wallpaper (Material You). */
const val WALLPAPER = 8
val hasWallpaperColors = Build.VERSION.SDK_INT >= 31

private fun hue(space: Int) = if (space == OWN) 44f else SPACE_HUES[space.mod(SPACE_HUES.size)]
/** In the order they are offered. */
val COLOR_CHOICES = listOf(SKY, OWN) + SPACE_HUES.indices.drop(1) + if (hasWallpaperColors) listOf(WALLPAPER) else emptyList()
fun colorName(space: Int) = when (space) { OWN -> "Pineapple, tinted"; WALLPAPER -> "From your wallpaper"; else -> SPACE_COLORS[space.mod(SPACE_COLORS.size)] }

/** The look everything starts with: white or black, quiet cards, and the fruit's own color. */
const val SKY = 0
/** The app's own color over the whole page. */
const val OWN = 9
internal val SkyDay = lightColorScheme(
    primary = Color(0xFF1F1F1F), onPrimary = Color.White, primaryContainer = Color(0xFFFFE9A6), onPrimaryContainer = Color(0xFF2A2000),
    secondary = Color(0xFF1F1F1F), onSecondary = Color.White, secondaryContainer = Color(0xFFFFE9A6), onSecondaryContainer = Color(0xFF2A2000),
    tertiary = Color(0xFF1F1F1F), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFE9A6), onTertiaryContainer = Color(0xFF2A2000),
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF1F1F1F), surface = Color.White, onSurface = Color(0xFF1F1F1F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF2F2F0), surfaceContainerHighest = Color(0xFFE8E8E5),
    onSurfaceVariant = Color(0xFF444746), outline = Color(0xFF747775), outlineVariant = Color(0xFFE7E7E4), error = Color(0xFFB3261E), errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
)
internal val SkyNight = darkColorScheme(
    primary = Color(0xFFFFD35C), onPrimary = Color(0xFF3A2B00), primaryContainer = Color(0xFF4A3A0A), onPrimaryContainer = Color(0xFFFFE9A6),
    secondary = Color(0xFFFFD35C), onSecondary = Color(0xFF3A2B00), secondaryContainer = Color(0xFF4A3A0A), onSecondaryContainer = Color(0xFFFFE9A6),
    tertiary = Color(0xFFFFD35C), onTertiary = Color(0xFF3A2B00), tertiaryContainer = Color(0xFF4A3A0A), onTertiaryContainer = Color(0xFFFFE9A6),
    background = Color.Black, onBackground = Color(0xFFE3E3E3), surface = Color(0xFF17181B), onSurface = Color(0xFFE3E3E3),
    surfaceContainerLowest = Color(0xFF050506), surfaceContainerLow = Color(0xFF121314), surfaceContainer = Color(0xFF121314), surfaceContainerHigh = Color(0xFF212224), surfaceContainerHighest = Color(0xFF2E2F32),
    onSurfaceVariant = Color(0xFFB4B8BC), outline = Color(0xFF8E918F), outlineVariant = Color(0xFF292A2D), error = Color(0xFFF2B8B5), errorContainer = Color(0xFF601410), onErrorContainer = Color(0xFFF9DEDC),
)

/** Any other color on the same quiet page. */
private fun quiet(h: Float, dark: Boolean): ColorScheme {
    val mark = if (dark) Color.hsl(h, .8f, .76f) else Color.hsl(h, .75f, .27f); val onMark = if (dark) Color.hsl(h, .6f, .13f) else Color.White
    val soft = if (dark) Color.hsl(h, .42f, .22f) else Color.hsl(h, .85f, .88f); val onSoft = if (dark) Color.hsl(h, .85f, .9f) else Color.hsl(h, .8f, .13f)
    return (if (dark) SkyNight else SkyDay).copy(primary = mark, onPrimary = onMark, primaryContainer = soft, onPrimaryContainer = onSoft, secondary = mark, onSecondary = onMark, secondaryContainer = soft, onSecondaryContainer = onSoft, tertiary = mark, onTertiary = onMark, tertiaryContainer = soft, onTertiaryContainer = onSoft)
        .let { if (dark) it else it.copy(surfaceContainerHigh = Color.hsl(h, .2f, .955f), surfaceContainerHighest = Color.hsl(h, .18f, .91f), outlineVariant = Color.hsl(h, .16f, .91f)) }
}

@Composable
fun swatch(space: Int): Color = if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) dynamicLightColorScheme(LocalContext.current).primary else if (space == SKY) Color(0xFFFFC21A) else Color.hsl(hue(space), 0.72f, 0.56f)

/** Material You's accents on the surfaces every other color has. The system's own surfaces can be grey or strongly tinted, depending on the wallpaper and the style chosen on the phone. */
@RequiresApi(31)
private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme = accents(if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), dark)

internal fun accents(it: ColorScheme, dark: Boolean): ColorScheme = (if (dark) SkyNight else SkyDay).copy(
    primary = it.primary, onPrimary = it.onPrimary, primaryContainer = it.primaryContainer, onPrimaryContainer = it.onPrimaryContainer,
    secondary = it.primary, onSecondary = it.onPrimary, secondaryContainer = it.primaryContainer, onSecondaryContainer = it.onPrimaryContainer,
    tertiary = it.primary, onTertiary = it.onPrimary, tertiaryContainer = it.primaryContainer, onTertiaryContainer = it.onPrimaryContainer,
)

/** The player: the space's color, or the wallpaper's where that would be yellow, on neutral dark so nothing tints what surrounds the picture. */
@Composable
internal fun playerScheme(space: Int, private: Boolean): ColorScheme {
    val context = LocalContext.current; val configuration = LocalConfiguration.current
    return remember(space, private, configuration) {
        val own = space == SKY || space == OWN
        val accent = when {
            private -> Night
            (own || space == WALLPAPER) && Build.VERSION.SDK_INT >= 31 -> dynamicDarkColorScheme(context)
            own || space == WALLPAPER -> SkyNight.copy(primary = Color.White, onPrimary = Color.Black, primaryContainer = Color(0xFF3A3A3E), onPrimaryContainer = Color.White, secondaryContainer = Color(0xFF3A3A3E), onSecondaryContainer = Color.White, tertiary = Color.White, onTertiary = Color.Black, tertiaryContainer = Color(0xFF3A3A3E), onTertiaryContainer = Color.White)
            else -> { val h = hue(space); val t = (h + 60f) % 360f; quiet(h, true).copy(secondaryContainer = Color.hsl(h, .24f, .24f), onSecondaryContainer = Color.hsl(h, .7f, .91f), tertiary = Color.hsl(t, .75f, .78f), onTertiary = Color.hsl(t, .6f, .13f), tertiaryContainer = Color.hsl(t, .4f, .26f), onTertiaryContainer = Color.hsl(t, .8f, .91f)) }
        }
        accent.copy(background = Color(0xFF111214), onBackground = Color(0xFFECECEE), surface = Color(0xFF111214), onSurface = Color(0xFFECECEE), surfaceContainerLow = Color(0xFF1C1D20), surfaceContainer = Color(0xFF1C1D20), surfaceContainerHigh = Color(0xFF28292D), surfaceContainerHighest = Color(0xFF36373C), onSurfaceVariant = Color(0xFFB9BABF), outline = Color(0xFF8A8B90), outlineVariant = Color(0xFF2C2D31))
    }
}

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

/** Inter (SIL Open Font License), with Latin, Greek and Cyrillic letters and the weights we use. Other scripts are written in the phone's own font. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal val Sans: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily(listOf(400, 500, 600, 700).map { w -> androidx.compose.ui.text.font.Font(app.pineapple.R.font.sans, androidx.compose.ui.text.font.FontWeight(w), variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w))) })

/** Material spaces its small text widely. Closer letters read calmer in lists. */
private val Letters = androidx.compose.material3.Typography().run {
    fun androidx.compose.ui.text.TextStyle.close(by: Float = 0f) = copy(fontFamily = Sans, letterSpacing = by.sp)
    fun androidx.compose.ui.text.TextStyle.bold(by: Float = 0f) = close(by).copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    copy(displayLarge = displayLarge.bold(-0.4f), displayMedium = displayMedium.bold(-0.4f), displaySmall = displaySmall.bold(-0.4f), headlineLarge = headlineLarge.bold(-0.4f), headlineMedium = headlineMedium.bold(-0.4f), headlineSmall = headlineSmall.bold(-0.4f), titleLarge = titleLarge.bold(-0.4f), titleMedium = titleMedium.bold(), titleSmall = titleSmall.bold(),
        bodyLarge = bodyLarge.close(), bodyMedium = bodyMedium.close(), bodySmall = bodySmall.close(), labelLarge = labelLarge.bold(), labelMedium = labelMedium.close(), labelSmall = labelSmall.close(0.1f))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PineappleTheme(space: Int, dark: Boolean = when (hour) { Hour.LIGHT -> false; Hour.DARK -> true; Hour.PHONE -> isSystemInDarkTheme() }, private: Boolean = false, content: @Composable () -> Unit) {
    val h = hue(space)
    val t = (h + 70f) % 360f
    val context = LocalContext.current
    Feel.load(context)
    val configuration = LocalConfiguration.current // Changes when the wallpaper colours do.
    val scheme = remember(space, dark, private, configuration) {
        if (private) Night else if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) wallpaperScheme(context, dark) else if (space == SKY) (if (dark) SkyNight else SkyDay) else if (space != OWN) quiet(h, dark) else if (dark) darkColorScheme(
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
    val shine = remember(scheme) { shine(scheme) }
    val frame = animateColorAsState(scheme.background, label = "frame")
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = Letters,
        shapes = Shapes(medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(26.dp)),
    ) { CompositionLocalProvider(LocalFrame provides frame, LocalShine provides shine, androidx.compose.foundation.LocalIndication provides if (!Feel.light) androidx.compose.material3.ripple() else Bloom(shine.lights), LocalContentColor provides scheme.onBackground, content = content) }
}
