package app.pineapple.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
    else Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        val letter = host.removePrefix("m.").removePrefix("en.").firstOrNull()?.uppercase() ?: "•"
        Text(letter, Modifier.clearAndSetSemantics {}, fontSize = (size.value * 0.48f).sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Slides up a little while fading in, on the drawing layer only. */
@Composable
fun Modifier.appear(): Modifier {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, spring(Spring.DampingRatioNoBouncy, 1400f)) }
    return graphicsLayer { alpha = t.value; translationY = (1 - t.value) * 36.dp.toPx() }
}

/** The top of a page, or its icon when there is no picture yet. */
@Composable
fun Preview(url: String, preview: Bitmap?, icons: Map<String, Bitmap>, modifier: Modifier, iconSize: Dp) {
    if (preview != null) Image(remember(preview) { preview.asImageBitmap() }, null, modifier, Alignment.TopCenter, ContentScale.FillWidth)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) { SiteIcon(url, icons, iconSize) }
}

/** Two stacked cards: the open-tabs symbol. */
@Composable
fun TabsGlyph(color: Color) = Canvas(Modifier.size(22.dp)) {
    val s = Stroke(1.8.dp.toPx())
    val r = CornerRadius(3.dp.toPx())
    drawRoundRect(color, Offset(3.dp.toPx(), 8.dp.toPx()), Size(16.dp.toPx(), 11.dp.toPx()), r, s)
    drawLine(color, Offset(6.dp.toPx(), 4.dp.toPx()), Offset(16.dp.toPx(), 4.dp.toPx()), s.width)
}

@Composable
fun Header(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Group(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    if (title != null) Header(title, Modifier.padding(start = 16.dp, bottom = 8.dp))
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(content = content) }
    if (footer != null) Text(footer, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Line(title: String, detail: String? = null, onClick: (() -> Unit)? = null, leading: (@Composable () -> Unit)? = null, trailing: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    leading?.invoke()
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    trailing()
}

@Composable
fun Divide() = HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
