package app.pineapple.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.interaction.MutableInteractionSource
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.core.Urls

/** The site's own icon, or its first letter until that arrives. */
@Composable
fun SiteIcon(url: String, icons: Map<String, Bitmap>, size: Dp = 28.dp) {
    val host = Urls.host(url)
    val icon = icons[host]
    if (icon != null) Image(remember(icon) { icon.asImageBitmap() }, null, Modifier.size(size).clip(RoundedCornerShape(size / 4)))
    else Badge(size) {
        val letter = host.removePrefix("m.").removePrefix("en.").firstOrNull()?.uppercase() ?: "•"
        Text(letter, Modifier.clearAndSetSemantics {}, fontSize = (size.value * 0.48f).sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A private tab never shows which site it is on outside its own page. */
@Composable
fun TabIcon(tab: app.pineapple.core.TabInfo, icons: Map<String, Bitmap>, size: Dp = 28.dp) = if (tab.private) Icon(Glyphs.Hidden, null, Modifier.size(size), tint = MaterialTheme.colorScheme.primary) else SiteIcon(tab.url, icons, size)

@Composable
fun Veil(modifier: Modifier) = Box(modifier.background(Color(0xFF0D0B13)), Alignment.Center) { Icon(Glyphs.Hidden, null, Modifier.size(40.dp), tint = Color(0xFFB9A2FF)) }

/** Slides up a little while fading in, on the drawing layer only. */
@Composable
fun Modifier.appear(): Modifier {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, spring(Spring.DampingRatioNoBouncy, 1400f)) }
    // Glass has to know where it really is to bend the right part of the page, so there it moves with layout.
    if (LocalGlass.current != null) return graphicsLayer { alpha = t.value }.offset { IntOffset(0, ((1 - t.value) * 36.dp.toPx()).toInt()) }
    return graphicsLayer { alpha = t.value; translationY = (1 - t.value) * 36.dp.toPx() }
}

/** The top of a page, or its icon when there is no picture yet. */
@Composable
fun Preview(url: String, preview: Bitmap?, icons: Map<String, Bitmap>, modifier: Modifier, iconSize: Dp) {
    if (preview != null) Image(remember(preview) { preview.asImageBitmap() }, null, modifier, Alignment.TopCenter, ContentScale.FillWidth)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) { SiteIcon(url, icons, iconSize) }
}

/** One card in front of another: the open-tabs symbol. */
@Composable
fun TabsGlyph(color: Color) = Canvas(Modifier.size(24.dp)) {
    val u = size.width / 24
    val line = Stroke(1.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    drawRoundRect(color, Offset(4 * u, 8.5f * u), Size(11.5f * u, 11.5f * u), CornerRadius(3.4f * u), line)
    drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(8.5f * u, 4 * u); lineTo(16.5f * u, 4 * u); quadraticTo(20 * u, 4 * u, 20 * u, 7.5f * u); lineTo(20 * u, 15.5f * u) }, color, style = line)
}

@Composable
fun Header(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Group(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    if (title != null) Header(title, Modifier.padding(start = 16.dp, bottom = 8.dp))
    CompositionLocalProvider(LocalInGroup provides true) { Column(Modifier.clip(MaterialTheme.shapes.large).card(MaterialTheme.shapes.large), content = content) }
    if (footer != null) Text(footer, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A row. Inside a [Group] it is its own segment; elsewhere it is plain. */
@Composable
fun Line(title: String, detail: String? = null, onClick: (() -> Unit)? = null, leading: (@Composable () -> Unit)? = null, on: Boolean = false, trailing: @Composable () -> Unit = {}) {
    val source = remember { MutableInteractionSource() }
    val action = if (onClick != null) Modifier.tap(source, onClick) else Modifier
    if (LocalInGroup.current) Segment(source, action, on) { LineContent(title, detail, leading, trailing) } else Column(action) { LineContent(title, detail, leading, trailing) }
}

@Composable
private fun LineContent(title: String, detail: String?, leading: (@Composable () -> Unit)?, trailing: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
) {
    leading?.invoke()
    Column(Modifier.weight(1f)) {
        Text(title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
    trailing()
}

@Composable
fun Symbol(icon: ImageVector): @Composable () -> Unit = { Mark(icon) }
