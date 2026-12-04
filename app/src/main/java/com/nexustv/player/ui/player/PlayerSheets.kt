package com.nexustv.player.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexustv.player.data.repo.ChannelRepository
import com.nexustv.player.domain.model.StreamStatus
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.components.GhostButton
import com.nexustv.player.ui.components.InfoPill
import com.nexustv.player.ui.components.StatusDot
import com.nexustv.player.ui.theme.NexusTheme

@Composable
fun TracksSheet(tracks: TrackOptions, vm: PlayerViewModel, onDismiss: () -> Unit) {
    val c = NexusTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Quality & tracks", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text("Only options provided by this stream are shown.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)

            if (tracks.video.size > 1) {
                SheetSection("Video quality")
                OptionRow("Auto (adaptive)", tracks.videoAuto) { vm.selectAutoVideo(); onDismiss() }
                tracks.video.forEach { o -> OptionRow(o.label, !tracks.videoAuto && o.selected) { vm.selectTrack(o); onDismiss() } }
            }
            if (tracks.audio.size > 1) {
                SheetSection("Audio")
                tracks.audio.forEach { o -> OptionRow(o.label, o.selected) { vm.selectTrack(o); onDismiss() } }
            }
            if (tracks.text.isNotEmpty()) {
                SheetSection("Subtitles")
                OptionRow("Off", tracks.textOff) { vm.disableSubtitles(); onDismiss() }
                tracks.text.forEach { o -> OptionRow(o.label, !tracks.textOff && o.selected) { vm.selectTrack(o); onDismiss() } }
            }
            if (tracks.video.size <= 1 && tracks.audio.size <= 1 && tracks.text.isEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "This stream offers a single video and audio track, so there is nothing to switch.",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                )
            }
        }
    }
}

@Composable
fun StreamsSheet(ui: PlayerUiState, vm: PlayerViewModel, onDismiss: () -> Unit) {
    val c = NexusTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Streams & sources", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            Text(
                "${ui.streams.size} unique stream${if (ui.streams.size == 1) "" else "s"} for ${ui.channel?.name ?: "this channel"}, merged from your playlists. " +
                    "If one fails, NEXUS TV tries the next automatically.",
                style = MaterialTheme.typography.bodySmall, color = c.textMuted,
            )
            Spacer(Modifier.height(12.dp))
            GhostButton("Check all streams now", { vm.checkCurrentChannel() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.NetworkCheck)
            Spacer(Modifier.height(12.dp))
            ui.streams.forEachIndexed { index, s ->
                val playing = ui.currentStream?.url == s.url
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(shape)
                        .background(if (playing) c.surfaceHigh else c.surfaceRaised)
                        .border(1.dp, if (playing) c.accentStart.copy(alpha = 0.6f) else c.glassBorder, shape)
                        .clickable { vm.switchStream(index); onDismiss() }
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(s.status)
                        Spacer(Modifier.width(8.dp))
                        Text("Stream ${index + 1}", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        s.quality?.let { Spacer(Modifier.width(8.dp)); InfoPill(it) }
                        if (s.geoBlocked) { Spacer(Modifier.width(6.dp)); InfoPill("Geo-restricted", color = c.warning) }
                        Spacer(Modifier.weight(1f))
                        if (playing) Icon(Icons.Rounded.PlayArrow, "Playing", tint = c.accentStart)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("From: ${s.sourceNames.joinToString()}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    val check = when (s.status) {
                        StreamStatus.UNKNOWN -> "Not checked yet"
                        StreamStatus.WORKING -> (s.message ?: "Check passed") + " · ${Format.relative(s.checkedAt)}" +
                            (s.latencyMs?.let { " · $it ms" } ?: "")
                        StreamStatus.BROKEN -> (s.message ?: "Failed") + " · ${Format.relative(s.checkedAt)}"
                    }
                    val via = when (s.checkedVia) {
                        ChannelRepository.VIA_PLAYBACK -> " (during playback)"
                        ChannelRepository.VIA_CHECK -> " (health check)"
                        else -> ""
                    }
                    Text(check + via, style = MaterialTheme.typography.bodySmall, color = if (s.status == StreamStatus.BROKEN) c.error else c.textMuted)
                    Text(s.url, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SheetSection(title: String) {
    val c = NexusTheme.colors
    Spacer(Modifier.height(18.dp))
    Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = c.accentStart)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = NexusTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (selected) c.accentStart else c.textPrimary, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Rounded.CheckCircle, "Selected", Modifier.size(20.dp), tint = c.accentStart)
    }
}
