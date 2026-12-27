package app.pineapple.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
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

/** A site's mark on a tile of its own: the known mark, else the icon the site sent, else its first letter in a color that stays the same for that site. Small ones go without the tile. */
@Composable
fun SiteIcon(url: String, icons: Map<String, Bitmap>, size: Dp = 28.dp) {
    val host = Urls.host(url); val s = MaterialTheme.colorScheme; val dark = s.background.luminance() < 0.4f
    val brand = remember(host) { Brand.of(host) }; val icon = icons[host]
    val tile = size >= 32.dp; val shape = RoundedCornerShape(size * 0.3f)
    if (brand == null && icon == null) {
        val hue = remember(host) { (host.hashCode() * 47).mod(360).toFloat() }
        val name = host.split('.').let { p -> if (p.size > 2 && p[0].length <= 3) p[1] else p[0] }
        Box(Modifier.size(size).background(if (dark) Color.hsl(hue, 0.35f, 0.22f) else Color.hsl(hue, 0.7f, 0.91f), shape), Alignment.Center) {
            Text(name.firstOrNull()?.uppercase() ?: "•", Modifier.clearAndSetSemantics {}, fontSize = with(LocalDensity.current) { (size * 0.46f).toSp() }, lineHeight = with(LocalDensity.current) { size.toSp() }, fontWeight = FontWeight.SemiBold, color = if (dark) Color.hsl(hue, 0.75f, 0.82f) else Color.hsl(hue, 0.6f, 0.32f))
        }
        return
    }
    // A pale mark, such as Snapchat's, would be lost on white: it becomes the tile instead.
    val pale = brand != null && !dark && brand.color.luminance() > 0.6f
    val ground = if (pale) brand!!.color else if (dark) s.surfaceContainerHigh else Color.White
    Box(Modifier.size(size).then(if (tile || pale) Modifier.background(ground, shape).border(1.dp, if (pale) Color.Transparent else s.outlineVariant, shape) else Modifier), Alignment.Center) {
        val inner = if (tile) size * 0.52f else if (pale) size * 0.7f else size
        if (brand != null) Icon(brand.mark, null, Modifier.size(if (tile || pale) inner else size * 0.9f), tint = if (pale) Color.Black else if (dark && brand.color.luminance() < 0.12f) Color.White else brand.color)
        else Image(remember(icon) { icon!!.asImageBitmap() }, null, Modifier.size(inner).clip(RoundedCornerShape(inner * 0.22f)))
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

/** A tab as a picture of its page, with its name under it. [corner] lies on the picture, top right. */
@Composable
fun TabFace(tab: app.pineapple.browser.Tab, preview: Bitmap?, icons: Map<String, Bitmap>, on: Boolean, shape: androidx.compose.ui.graphics.Shape, picture: Modifier, iconSize: Dp, corner: @Composable () -> Unit = {}) = Column {
    val s = MaterialTheme.colorScheme
    Box(picture.clip(shape).background(s.surfaceContainerLow).then(if (on) Modifier.border(2.dp, s.primary, shape).padding(4.dp).clip(RoundedCornerShape(13.dp)) else Modifier.border(1.dp, s.outlineVariant, shape))) {
        if (tab.info.private) Veil(Modifier.fillMaxSize()) else Preview(tab.info.url, preview, icons, Modifier.fillMaxSize(), iconSize)
        Box(Modifier.align(Alignment.TopEnd)) { corner() }
    }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        TabIcon(tab.info, icons, 16.dp)
        Text(if (tab.info.private) "Private tab" else tab.info.title.ifEmpty { Urls.host(tab.info.url) }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = s.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (tab.info.pinned) Icon(Glyphs.Pin, "Pinned", Modifier.size(14.dp), tint = s.onSurfaceVariant)
    }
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
