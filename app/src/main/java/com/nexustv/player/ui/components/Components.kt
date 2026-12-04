package com.nexustv.player.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.nexustv.player.domain.model.StreamStatus
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.theme.NexusTheme
import kotlin.math.abs

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = NexusTheme.colors
    Column(
        modifier = modifier
            .clip(shape)
            .background(c.surface)
            .background(c.glassBrush)
            .border(1.dp, c.glassBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** The NEXUS TV mark: gradient screen frame with a play symbol. */
@Composable
fun NexusMark(size: Dp, modifier: Modifier = Modifier) {
    val c = NexusTheme.colors
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val stroke = w * 0.075f
        val brush = Brush.linearGradient(listOf(c.accentStart, c.accentEnd), Offset.Zero, Offset(w, w))
        drawRoundRect(
            brush = brush,
            topLeft = Offset(stroke, w * 0.14f),
            size = Size(w - stroke * 2, w * 0.62f),
            cornerRadius = CornerRadius(w * 0.16f),
            style = Stroke(width = stroke),
        )
        val path = Path().apply {
            moveTo(w * 0.40f, w * 0.30f)
            lineTo(w * 0.66f, w * 0.45f)
            lineTo(w * 0.40f, w * 0.60f)
            close()
        }
        drawPath(path, Color.White)
        drawLine(brush, Offset(w * 0.32f, w * 0.90f), Offset(w * 0.68f, w * 0.90f), strokeWidth = stroke * 0.85f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

@Composable
fun NexusWordmark(modifier: Modifier = Modifier, markSize: Dp = 28.dp, textSize: Int = 20) {
    val c = NexusTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        NexusMark(markSize)
        Spacer(Modifier.width(10.dp))
        Text("NEXUS", color = c.textPrimary, fontSize = textSize.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Spacer(Modifier.width(6.dp))
        Text("TV", color = c.accentStart, fontSize = textSize.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
    }
}

private val monogramPalettes = listOf(
    listOf(Color(0xFF3DD6F5), Color(0xFF2A6CF0)),
    listOf(Color(0xFF7B5CFF), Color(0xFFB74DFF)),
    listOf(Color(0xFFFF5C8A), Color(0xFFFF8A4C)),
    listOf(Color(0xFF2ED47A), Color(0xFF0FA3B1)),
    listOf(Color(0xFFFFB547), Color(0xFFFF6B4A)),
    listOf(Color(0xFF5C7CFF), Color(0xFF3DD6F5)),
)

/** Channel logo with a generated monogram tile when the logo is missing or fails to load. */
@Composable
fun ChannelLogo(
    name: String,
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 14.dp,
    innerPadding: Dp = 10.dp,
) {
    val c = NexusTheme.colors
    var loaded by remember(url) { mutableStateOf(false) }
    val colors = monogramPalettes[abs(name.hashCode()) % monogramPalettes.size]
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (loaded) Brush.verticalGradient(listOf(c.surfaceHigh, c.surfaceRaised)) else Brush.linearGradient(colors.map { it.copy(alpha = 0.85f) }))
            .border(1.dp, c.glassBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Text(
                Format.initials(name),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
        }
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                contentDescription = name,
                contentScale = ContentScale.Fit,
                onState = { state -> loaded = state is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            )
        }
    }
}

@Composable
fun StatusDot(status: StreamStatus, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    val c = NexusTheme.colors
    val color = when (status) {
        StreamStatus.WORKING -> c.success
        StreamStatus.BROKEN -> c.error
        StreamStatus.UNKNOWN -> c.textMuted
    }
    Box(modifier.size(size).clip(CircleShape).background(color))
}

fun statusText(status: StreamStatus, checkedAt: Long?): String = when (status) {
    StreamStatus.WORKING -> "Live check passed · ${Format.relative(checkedAt)}"
    StreamStatus.BROKEN -> "Stream unavailable · checked ${Format.relative(checkedAt)}"
    StreamStatus.UNKNOWN -> "Not checked yet"
}

@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    val c = NexusTheme.colors
    val transition = rememberInfiniteTransition(label = "live")
    val alpha by transition.animateFloat(
        initialValue = 1f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "liveAlpha",
    )
    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(c.live)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = alpha)))
        Spacer(Modifier.width(5.dp))
        Text("LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun NexusChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    count: Int? = null,
) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .clip(shape)
            .then(
                if (selected) Modifier.background(c.accentBrush)
                else Modifier.background(c.surfaceRaised).border(1.dp, c.glassBorder, shape)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(16.dp), tint = if (selected) Color.Black else c.textSecondary)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            color = if (selected) Color.Black else c.textPrimary,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                Format.count(count),
                color = if (selected) Color.Black.copy(alpha = 0.6f) else c.textMuted,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = NexusTheme.colors
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        if (actionLabel != null && onAction != null) {
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = c.accentStart,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(6.dp),
            )
        }
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = NexusTheme.colors
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) c.accentBrush else Brush.linearGradient(listOf(c.surfaceHigh, c.surfaceHigh)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = Color.Black)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Color.Black, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color? = null,
) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, c.glassBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = tint ?: c.textPrimary)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = tint ?: c.textPrimary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    tint: Color? = null,
    background: Color? = null,
) {
    val c = NexusTheme.colors
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(background ?: Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(size * 0.5f), tint = tint ?: c.textPrimary)
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val c = NexusTheme.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(c.accentEnd.copy(alpha = 0.35f), Color.Transparent))),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(c.surfaceRaised).border(1.dp, c.glassBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, Modifier.size(28.dp), tint = c.accentStart) }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            GradientButton(actionLabel, onAction)
        }
        if (secondaryLabel != null && onSecondary != null) {
            Spacer(Modifier.height(10.dp))
            GhostButton(secondaryLabel, onSecondary)
        }
    }
}

@Composable
fun Shimmer(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(16.dp)) {
    val c = NexusTheme.colors
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -400f, targetValue = 1200f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "shimmerX",
    )
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(c.surfaceRaised, c.surfaceHigh, c.surfaceRaised),
                    start = Offset(x, 0f), end = Offset(x + 400f, 200f),
                )
            )
    )
}

@Composable
fun InfoPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color? = null,
) {
    val c = NexusTheme.colors
    val tint = color ?: c.textSecondary
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(14.dp), tint = tint)
            Spacer(Modifier.width(5.dp))
        }
        Text(text, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ScreenTitleBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = NexusTheme.colors
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(start = if (onBack == null) 4.dp else 0.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}
