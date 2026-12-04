package com.nexustv.player.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nexustv.player.AppContainer
import com.nexustv.player.data.db.SourceEntity
import com.nexustv.player.data.repo.ChannelRepository
import com.nexustv.player.data.repo.HealthCheckState
import com.nexustv.player.data.repo.HealthSummary
import com.nexustv.player.data.repo.RefreshState
import com.nexustv.player.data.repo.RefreshSummary
import com.nexustv.player.data.source.SourceScope
import com.nexustv.player.domain.model.StreamStatus
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.CircleIconButton
import com.nexustv.player.ui.components.GhostButton
import com.nexustv.player.ui.components.GlassCard
import com.nexustv.player.ui.components.GradientButton
import com.nexustv.player.ui.components.InfoPill
import com.nexustv.player.ui.components.SectionHeader
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SourcesUiState(
    val sources: List<SourceEntity> = emptyList(),
    val channelCount: Int = 0,
    val working: Int = 0,
    val broken: Int = 0,
    val unknown: Int = 0,
    val refresh: RefreshState = RefreshState.Idle,
    val health: HealthCheckState = HealthCheckState.Idle,
    val lastRefresh: RefreshSummary? = null,
    val lastHealth: HealthSummary? = null,
    val lastHealthAt: Long? = null,
    val indiaOnly: Boolean = true,
    val online: Boolean = true,
)

class SourcesViewModel(private val container: AppContainer) : ViewModel() {
    private val repo: ChannelRepository = container.channelRepository

    val state: StateFlow<SourcesUiState> = combine(
        repo.sources,
        repo.allChannels,
        combine(repo.refreshState, repo.healthState, repo.lastRefresh, repo.lastHealth) { a, b, c, d -> Quad(a, b, c, d) },
        container.settings.settings,
        container.isOnline,
    ) { sources, channels, q, prefs, online ->
        SourcesUiState(
            sources = sources,
            channelCount = channels.size,
            working = channels.count { it.status == StreamStatus.WORKING },
            broken = channels.count { it.status == StreamStatus.BROKEN },
            unknown = channels.count { it.status == StreamStatus.UNKNOWN },
            refresh = q.a, health = q.b, lastRefresh = q.c, lastHealth = q.d,
            lastHealthAt = prefs.lastHealthCheckAt,
            indiaOnly = prefs.indiaOnly,
            online = online,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SourcesUiState())

    fun refreshAll() = repo.refreshInBackground(force = true)
    fun checkAll() = repo.startHealthCheck(null, onlyUnchecked = false)
    fun checkUnchecked() = repo.startHealthCheck(null, onlyUnchecked = true)
    fun cancelCheck() = repo.cancelHealthCheck()
    fun setEnabled(id: String, enabled: Boolean) { viewModelScope.launch { repo.setSourceEnabled(id, enabled) } }
    fun delete(id: String) { viewModelScope.launch { repo.deleteSource(id) } }
    fun restoreDefaults() { viewModelScope.launch { repo.restoreDefaultSources() } }
    fun setIndiaOnly(v: Boolean) {
        viewModelScope.launch {
            container.settings.setIndiaOnly(v)
            repo.onRegionFilterChanged()
        }
    }

    suspend fun save(id: String?, name: String, url: String, scope: SourceScope): String? =
        if (id == null) repo.addSource(name, url, scope) else repo.updateSource(id, name, url, scope)
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

private data class EditTarget(val source: SourceEntity?)

@Composable
fun SourcesScreen() {
    val vm = nexusViewModel { c, _ -> SourcesViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var deleting by remember { mutableStateOf<SourceEntity?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }

    val enabledSources = state.sources.filter { it.enabled }
    val totalStreams = enabledSources.sumOf { it.acceptedEntries }

    LazyColumn(
        Modifier.fillMaxSize().background(c.background).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Playlist Manager", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                    Text("Merge sources · remove duplicates · check streams", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
                CircleIconButton(Icons.Rounded.Add, "Add source", { editing = EditTarget(null) })
            }
        }

        // Summary
        item {
            GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Layers, null, tint = c.accentStart, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${Format.count(totalStreams)} streams → ${Format.count(state.channelCount)} unique channels",
                        style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${enabledSources.size} of ${state.sources.size} sources enabled. Duplicates are merged by channel ID, name and URL; every working stream is kept as a backup.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoPill("${state.working} passed", icon = Icons.Rounded.CheckCircle, color = c.success)
                    InfoPill("${state.broken} failed", icon = Icons.Rounded.ErrorOutline, color = c.error)
                    InfoPill("${state.unknown} unchecked", color = c.textMuted)
                }
                state.lastRefresh?.let { r ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Last refresh ${Format.relative(r.finishedAt)} · ${r.updated} updated, ${r.notModified} unchanged, ${r.failed} failed",
                        style = MaterialTheme.typography.labelMedium, color = c.textMuted,
                    )
                }
                state.lastHealthAt?.let {
                    Text("Last stream check ${Format.relative(it)}", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                }
                if (!state.online) {
                    Spacer(Modifier.height(10.dp))
                    InfoPill("Offline — showing cached channels", icon = Icons.Rounded.CloudOff, color = c.warning)
                }

                val refresh = state.refresh
                if (refresh is RefreshState.Running) {
                    Spacer(Modifier.height(14.dp))
                    Text("Refreshing playlists ${refresh.done}/${refresh.total}…", style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { if (refresh.total == 0) 0f else refresh.done / refresh.total.toFloat() },
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = c.accentStart, trackColor = c.surfaceHigh,
                    )
                }
                val health = state.health
                if (health is HealthCheckState.Running) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Checking streams ${health.done}/${health.total}", style = MaterialTheme.typography.labelLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::cancelCheck) { Text("Cancel") }
                    }
                    LinearProgressIndicator(
                        progress = { if (health.total == 0) 0f else health.done / health.total.toFloat() },
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = c.success, trackColor = c.surfaceHigh,
                    )
                } else state.lastHealth?.let { h ->
                    Spacer(Modifier.height(6.dp))
                    Text("Last check: ${h.checked} streams · ${h.working} working · ${h.broken} not responding", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                }

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradientButton(
                        "Refresh all", vm::refreshAll, Modifier.weight(1f), icon = Icons.Rounded.Refresh,
                        enabled = state.refresh !is RefreshState.Running && state.online,
                    )
                    GhostButton("Check streams", { if (state.health is HealthCheckState.Running) vm.cancelCheck() else vm.checkAll() }, Modifier.weight(1f), icon = Icons.Rounded.HealthAndSafety)
                }
                if (state.unknown > 0 && state.health !is HealthCheckState.Running) {
                    TextButton(onClick = vm::checkUnchecked) { Text("Only check the ${state.unknown} unchecked channels") }
                }
            }
        }

        // Region filter
        item {
            GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Flag, null, tint = c.warning, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Indian channels only", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(
                            "Keeps channels tagged India (country IN, “.in” IDs or India groups) in every language. Turn off to include the world.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(state.indiaOnly, vm::setIndiaOnly, colors = nexusSwitchColors())
                }
            }
        }

        item { SectionHeader("Sources", subtitle = "Each enabled source is fetched, parsed and merged", actionLabel = "Restore defaults", onAction = { confirmRestore = true }) }

        items(state.sources, key = { it.id }) { src ->
            SourceCard(
                src,
                onToggle = { vm.setEnabled(src.id, it) },
                onEdit = { editing = EditTarget(src) },
                onDelete = { deleting = src },
            )
        }
    }

    editing?.let { target ->
        SourceDialog(target.source, onDismiss = { editing = null }, onSave = { id, name, url, scope -> vm.save(id, name, url, scope) })
    }
    deleting?.let { src ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = c.surfaceRaised,
            title = { Text("Delete “${src.name}”?", color = c.textPrimary) },
            text = { Text("Its streams are removed and channels only found in this source disappear.", color = c.textSecondary) },
            confirmButton = { TextButton(onClick = { vm.delete(src.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            containerColor = c.surfaceRaised,
            title = { Text("Restore default sources?", color = c.textPrimary) },
            text = { Text("Built-in sources are reset to their original URLs and enabled state. Your custom sources stay.", color = c.textSecondary) },
            confirmButton = { TextButton(onClick = { vm.restoreDefaults(); confirmRestore = false }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun nexusSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = NexusTheme.colors.textPrimary,
    checkedTrackColor = NexusTheme.colors.accentStart,
    uncheckedThumbColor = NexusTheme.colors.textMuted,
    uncheckedTrackColor = NexusTheme.colors.surfaceHigh,
    uncheckedBorderColor = NexusTheme.colors.glassBorder,
)

@Composable
private fun SourceCard(src: SourceEntity, onToggle: (Boolean) -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val c = NexusTheme.colors
    val statusColor = when (src.lastStatus) {
        ChannelRepository.STATUS_OK, ChannelRepository.STATUS_NOT_MODIFIED -> c.success
        ChannelRepository.STATUS_ERROR -> c.error
        else -> c.textMuted
    }
    val statusLabel = when (src.lastStatus) {
        ChannelRepository.STATUS_OK -> "Updated"
        ChannelRepository.STATUS_NOT_MODIFIED -> "Up to date"
        ChannelRepository.STATUS_ERROR -> "Failed"
        else -> if (src.enabled) "Not fetched yet" else "Disabled"
    }
    GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(src.name, style = MaterialTheme.typography.titleMedium, color = if (src.enabled) c.textPrimary else c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (!src.isDefault) { Spacer(Modifier.width(8.dp)); InfoPill("Custom", color = c.accentEnd) }
                }
                Text(src.url, style = MaterialTheme.typography.labelSmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Switch(src.enabled, onToggle, colors = nexusSwitchColors())
        }
        if (src.description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(src.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            InfoPill(statusLabel, color = statusColor)
            InfoPill(SourceScope.entries.firstOrNull { it.name == src.scope }?.let { if (it == SourceScope.INDIA) "India list" else "Worldwide → filtered" } ?: src.scope)
        }
        Spacer(Modifier.height(8.dp))
        MetaLine(Icons.Rounded.Schedule, "Last fetch: ${src.lastFetchAt?.let { Format.relative(it) } ?: "never"}" + (src.lastSuccessAt?.let { " · last success ${Format.relative(it)}" } ?: ""))
        if (src.totalEntries > 0) {
            MetaLine(Icons.Rounded.Layers, "${Format.count(src.acceptedEntries)} kept of ${Format.count(src.totalEntries)} entries" + if (src.malformedEntries > 0) " · ${src.malformedEntries} malformed skipped" else "")
        }
        src.lastMessage?.takeIf { it.isNotBlank() }?.let {
            MetaLine(if (src.lastStatus == ChannelRepository.STATUS_ERROR) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, it, if (src.lastStatus == ChannelRepository.STATUS_ERROR) c.error else c.textMuted)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Edit") }
            if (!src.isDefault) {
                TextButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = c.error); Spacer(Modifier.width(6.dp)); Text("Delete", color = c.error) }
            }
        }
    }
}

@Composable
private fun MetaLine(icon: ImageVector, text: String, color: androidx.compose.ui.graphics.Color = NexusTheme.colors.textMuted) {
    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(14.dp).padding(top = 2.dp), tint = color)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun SourceDialog(
    source: SourceEntity?,
    onDismiss: () -> Unit,
    onSave: suspend (String?, String, String, SourceScope) -> String?,
) {
    val c = NexusTheme.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(source?.name.orEmpty()) }
    var url by remember { mutableStateOf(source?.url.orEmpty()) }
    var region by remember { mutableStateOf(SourceScope.entries.firstOrNull { it.name == source?.scope } ?: SourceScope.MIXED) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accentStart, unfocusedBorderColor = c.glassBorder,
        focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, cursorColor = c.accentStart,
        focusedLabelColor = c.accentStart, unfocusedLabelColor = c.textMuted,
    )

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = c.surfaceRaised,
        title = { Text(if (source == null) "Add playlist source" else "Edit source", color = c.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it; error = null }, label = { Text("Name") }, singleLine = true, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it.trim(); error = null }, label = { Text("M3U / M3U8 URL") }, singleLine = true, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                Text("Playlist type", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                SourceScope.entries.forEach { s ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { region = s }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(region == s, { region = s })
                        Text(s.label, color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text("Only use playlists you're allowed to access. URLs must start with http:// or https://.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                error?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(16.dp), tint = c.error)
                        Spacer(Modifier.width(6.dp))
                        Text(it, color = c.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                saving = true
                scope.launch {
                    val result = onSave(source?.id, name.trim(), url.trim(), region)
                    saving = false
                    if (result == null) onDismiss() else error = result
                }
            }) { Text(if (saving) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } },
    )
}
