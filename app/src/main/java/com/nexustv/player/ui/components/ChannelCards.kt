package com.nexustv.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.domain.model.StreamStatus
import com.nexustv.player.ui.theme.NexusTheme

private fun Channel.subtitle(): String {
    val parts = ArrayList<String>()
    categories.firstOrNull()?.let { parts += it }
    countries.firstOrNull()?.let { parts += Countries.name(it) }
    return parts.joinToString(" · ").ifEmpty { "Live TV" }
}

/** Grid tile used on the dashboard and in the channel browser. */
@Composable
fun ChannelTile(
    channel: Channel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(c.surface)
            .background(c.glassBrush)
            .border(1.dp, c.glassBorder, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
            ChannelLogo(channel.name, channel.logo, Modifier.matchParentSize(), corner = 12.dp, innerPadding = 14.dp)
            Row(Modifier.align(Alignment.TopEnd).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (channel.isFavorite) {
                    Icon(Icons.Rounded.Favorite, "Favourite", Modifier.size(16.dp), tint = c.live)
                    Spacer(Modifier.width(4.dp))
                }
                StatusDot(channel.status)
            }
            if (channel.sourceCount > 1) {
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Layers, null, Modifier.size(11.dp), tint = Color.White)
                    Spacer(Modifier.width(3.dp))
                    Text("${channel.sourceCount}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(channel.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(channel.subtitle(), style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Large card for horizontal rails (Continue Watching etc.). */
@Composable
fun ChannelRailCard(
    channel: Channel,
    caption: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .width(if (large) 230.dp else 150.dp)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
            ChannelLogo(channel.name, channel.logo, Modifier.matchParentSize(), corner = 18.dp, innerPadding = if (large) 26.dp else 16.dp)
            if (large) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clip(shape)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                )
                LiveBadge(Modifier.align(Alignment.TopStart).padding(10.dp))
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.PlayArrow, "Play", tint = Color.White) }
            }
            StatusDot(channel.status, Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(channel.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
        Text(caption ?: channel.subtitle(), style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

@Composable
fun ChannelListItem(
    channel: Channel,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlighted) c.surfaceHigh else c.surface)
            .then(if (highlighted) Modifier.border(1.dp, c.accentStart.copy(alpha = 0.6f), shape) else Modifier.border(1.dp, c.glassBorder, shape))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel.name, channel.logo, Modifier.width(72.dp).aspectRatio(16f / 10f), corner = 10.dp, innerPadding = 7.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(channel.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (channel.isFavorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Rounded.Favorite, null, Modifier.size(14.dp), tint = c.live)
                }
            }
            Text(channel.subtitle(), style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(channel.status, size = 6.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    when (channel.status) {
                        StreamStatus.WORKING -> "Check passed"
                        StreamStatus.BROKEN -> "Unavailable"
                        StreamStatus.UNKNOWN -> "Unchecked"
                    } + " · ${channel.sourceCount} source${if (channel.sourceCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textSecondary,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun ChannelActionsSheet(
    channel: Channel,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHide: () -> Unit,
    onCheck: () -> Unit,
) {
    val c = NexusTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel.name, channel.logo, Modifier.width(84.dp).aspectRatio(16f / 10f), corner = 12.dp, innerPadding = 8.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(channel.name, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, maxLines = 2)
                    Text(channel.subtitle(), style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(channel.status)
                Spacer(Modifier.width(8.dp))
                Text(statusText(channel.status, channel.lastCheckedAt), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Text(
                "${channel.streamCount} stream${if (channel.streamCount == 1) "" else "s"} from ${channel.sourceCount} source${if (channel.sourceCount == 1) "" else "s"}",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted,
            )
            Spacer(Modifier.height(16.dp))
            SheetAction(Icons.Rounded.PlayArrow, "Watch now") { onPlay(); onDismiss() }
            SheetAction(
                if (channel.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (channel.isFavorite) "Remove from My List" else "Add to My List",
            ) { onToggleFavorite(); onDismiss() }
            SheetAction(Icons.Rounded.NetworkCheck, "Check stream now") { onCheck(); onDismiss() }
            SheetAction(Icons.Rounded.VisibilityOff, "Hide channel") { onHide(); onDismiss() }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = NexusTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(icon, null, tint = c.textPrimary)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
    }
}
