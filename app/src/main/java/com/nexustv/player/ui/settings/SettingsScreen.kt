package com.nexustv.player.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nexustv.player.AppContainer
import com.nexustv.player.BuildConfig
import com.nexustv.player.data.settings.AppSettings
import com.nexustv.player.data.settings.DEFAULT_EPG_URL
import com.nexustv.player.domain.model.AspectMode
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.StartupScreen
import com.nexustv.player.domain.model.ThemeMode
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.ChannelLogo
import com.nexustv.player.ui.components.GlassCard
import com.nexustv.player.ui.components.NexusWordmark
import com.nexustv.player.ui.sources.nexusSwitchColors
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val s = container.settings
    private val repo = container.channelRepository

    val settings: StateFlow<AppSettings?> = s.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val hidden: StateFlow<List<Channel>> = repo.allChannels.map { l -> l.filter { it.isHidden } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun io(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    fun theme(v: ThemeMode) = io { s.setTheme(v) }
    fun startup(v: StartupScreen) = io { s.setStartup(v) }
    fun aspect(v: AspectMode) = io { s.setAspect(v) }
    fun autoPlay(v: Boolean) = io { s.setAutoPlay(v) }
    fun autoFullscreen(v: Boolean) = io { s.setAutoFullscreen(v) }
    fun software(v: Boolean) = io { s.setPreferSoftwareDecoding(v) }
    fun subtitles(v: Boolean) = io { s.setSubtitlesEnabled(v) }
    fun subtitleLang(v: String) = io { s.setSubtitleLanguage(v) }
    fun keepOn(v: Boolean) = io { s.setKeepScreenOn(v) }
    fun autoHealth(v: Boolean) = io { s.setAutoHealthCheck(v) }
    fun refreshHours(v: Int) = io { s.setAutoRefreshHours(v); runCatching { container.refreshScheduler.apply(v) } }
    fun indiaOnly(v: Boolean) = io { s.setIndiaOnly(v); repo.onRegionFilterChanged() }
    fun epgUrl(v: String) = io { s.setEpgUrl(v); container.epgRepository.clear(); container.epgRepository.load() }
    fun reloadGuide() = io { container.epgRepository.load() }
    fun refreshNow() = repo.refreshInBackground(force = true)
    fun clearChannelCache() = io { repo.clearChannelCache(); repo.refreshInBackground(force = true) }
    fun restoreSources() = io { repo.restoreDefaultSources() }
    fun clearTemp() = io { container.clearTemporaryCaches() }
    fun clearHistory() = io { repo.clearHistory() }
    fun unhide(key: String) = io { repo.setHidden(key, false) }
    fun unhideAll() = io { repo.unhideAll() }
    fun resetAll() = io {
        repo.resetAllData()
        container.epgRepository.clear()
        s.resetAll()
        container.clearTemporaryCaches()
        runCatching { container.refreshScheduler.apply(AppSettings().autoRefreshHours) }
        repo.ensureDefaultSources()
        repo.refreshInBackground(force = true)
    }
}

private sealed interface Dialog {
    data object Theme : Dialog
    data object Startup : Dialog
    data object Aspect : Dialog
    data object Refresh : Dialog
    data object SubLang : Dialog
    data object Epg : Dialog
    data object Hidden : Dialog
    data object Language : Dialog
    data object Licenses : Dialog
    data object Privacy : Dialog
    data class Confirm(val title: String, val message: String, val action: () -> Unit) : Dialog
}

private val REFRESH_OPTIONS = listOf(0 to "Off (manual only)", 6 to "Every 6 hours", 12 to "Every 12 hours", 24 to "Daily", 72 to "Every 3 days")
private val SUB_LANGS = listOf("en" to "English", "hi" to "Hindi", "ta" to "Tamil", "te" to "Telugu", "bn" to "Bengali", "mr" to "Marathi", "kn" to "Kannada", "ml" to "Malayalam", "gu" to "Gujarati", "pa" to "Punjabi")

@Composable
fun SettingsScreen(onSources: () -> Unit) {
    val vm = nexusViewModel { c, _ -> SettingsViewModel(c) }
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    val ctx = LocalContext.current
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val p = prefs ?: return Box(Modifier.fillMaxSize().background(c.background))
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    LazyColumn(
        Modifier.fillMaxSize().background(c.background).statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text("Make NEXUS TV yours", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
        }
        item {
            Group("General") {
                Nav(Icons.Rounded.Palette, "Theme", p.theme.label) { dialog = Dialog.Theme }
                Nav(Icons.Rounded.Language, "Language", "English") { dialog = Dialog.Language }
                Nav(Icons.Rounded.RocketLaunch, "Open app on", p.startup.label) { dialog = Dialog.Startup }
                Nav(Icons.Rounded.VisibilityOff, "Hidden channels", if (hidden.isEmpty()) "None" else "${hidden.size} hidden") { dialog = Dialog.Hidden }
            }
        }
        item {
            Group("Playback") {
                Nav(Icons.Rounded.AspectRatio, "Default aspect ratio", p.aspect.label) { dialog = Dialog.Aspect }
                Toggle(Icons.Rounded.PlayCircle, "Auto-play", "Start playing as soon as a channel opens", p.autoPlay, vm::autoPlay)
                Toggle(Icons.Rounded.Fullscreen, "Open in fullscreen", "Rotate to landscape when playback starts", p.autoFullscreen, vm::autoFullscreen)
                Toggle(Icons.Rounded.Memory, "Prefer software decoding", "Try if some channels show a black screen or green artefacts", p.preferSoftwareDecoding, vm::software)
                Toggle(Icons.Rounded.ClosedCaption, "Subtitles", "Show subtitles when a stream provides them", p.subtitlesEnabled, vm::subtitles)
                Nav(Icons.Rounded.ClosedCaption, "Preferred subtitle language", SUB_LANGS.firstOrNull { it.first == p.subtitleLanguage }?.second ?: p.subtitleLanguage) { dialog = Dialog.SubLang }
                Toggle(Icons.Rounded.Lightbulb, "Keep screen on", "While a channel is playing", p.keepScreenOn, vm::keepOn)
            }
        }
        item {
            Group("Playlists") {
                Nav(Icons.AutoMirrored.Rounded.PlaylistPlay, "Playlist Manager", "Sources, stream checks and duplicates", onClick = onSources)
                Toggle(Icons.Rounded.Flag, "Indian channels only", "All Indian languages; turn off for worldwide", p.indiaOnly, vm::indiaOnly)
                Nav(Icons.Rounded.AutoMode, "Auto-refresh", REFRESH_OPTIONS.firstOrNull { it.first == p.autoRefreshHours }?.second ?: "Every ${p.autoRefreshHours} hours") { dialog = Dialog.Refresh }
                Toggle(Icons.Rounded.HealthAndSafety, "Check new streams automatically", "Tests unchecked streams after each refresh", p.autoHealthCheck, vm::autoHealth)
                Nav(Icons.Rounded.Refresh, "Refresh now", "Download all enabled playlists") { vm.refreshNow(); toast("Refreshing playlists…") }
                Nav(Icons.Rounded.CleaningServices, "Clear channel cache", "Rebuild the channel list from scratch") {
                    dialog = Dialog.Confirm("Clear channel cache?", "Cached channels and stream checks are removed and playlists are downloaded again. Favourites stay.") { vm.clearChannelCache() }
                }
                Nav(Icons.Rounded.RestartAlt, "Restore default sources", "Reset built-in playlist URLs") {
                    dialog = Dialog.Confirm("Restore default sources?", "Built-in sources go back to their original settings. Custom sources stay.") { vm.restoreSources() }
                }
            }
        }
        item {
            Group("TV Guide") {
                Nav(Icons.Rounded.CalendarMonth, "Guide (XMLTV) URL", p.epgUrl) { dialog = Dialog.Epg }
                Nav(
                    Icons.Rounded.Refresh, "Reload guide",
                    p.epgLastLoadedAt?.let { "Last loaded ${Format.relative(it)}" + (p.epgLastMessage?.let { m -> " · $m" } ?: "") } ?: "Not loaded yet",
                ) { vm.reloadGuide(); toast("Loading guide…") }
            }
        }
        item {
            Group("Storage") {
                Nav(Icons.Rounded.Storage, "Clear temporary cache", "Images and network cache") { vm.clearTemp(); toast("Temporary cache cleared") }
                Nav(Icons.Rounded.History, "Clear watch history", "Continue Watching and Recent") {
                    dialog = Dialog.Confirm("Clear watch history?", "Favourites are not affected.") { vm.clearHistory() }
                }
                Nav(Icons.Rounded.DeleteForever, "Reset all data", "Favourites, history, sources and settings", tint = c.error) {
                    dialog = Dialog.Confirm("Reset everything?", "This deletes favourites, history, hidden channels, custom sources and all settings. It can't be undone.") { vm.resetAll(); toast("App reset") }
                }
            }
        }
        item {
            Group("About") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    NexusWordmark(markSize = 32.dp, textSize = 20)
                    Spacer(Modifier.weight(1f))
                    Text("v${BuildConfig.VERSION_NAME}", color = c.textMuted, style = MaterialTheme.typography.labelLarge)
                }
                Nav(Icons.Rounded.Info, "Developer", "NEXUS TV · built for Redshot")
                Nav(Icons.Rounded.Code, "Open-source licences", "Libraries used in this app") { dialog = Dialog.Licenses }
                Nav(Icons.Rounded.Policy, "Privacy", "No account, no analytics, no tracking") { dialog = Dialog.Privacy }
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        Dialog.Theme -> Choice("Theme", ThemeMode.entries.map { it to it.label }, p.theme, { vm.theme(it) }) { dialog = null }
        Dialog.Startup -> Choice("Open app on", StartupScreen.entries.map { it to it.label }, p.startup, { vm.startup(it) }) { dialog = null }
        Dialog.Aspect -> Choice("Default aspect ratio", AspectMode.entries.map { it to it.label }, p.aspect, { vm.aspect(it) }) { dialog = null }
        Dialog.Refresh -> Choice("Auto-refresh playlists", REFRESH_OPTIONS, p.autoRefreshHours, { vm.refreshHours(it) }) { dialog = null }
        Dialog.SubLang -> Choice("Subtitle language", SUB_LANGS, p.subtitleLanguage, { vm.subtitleLang(it) }) { dialog = null }
        Dialog.Language -> Info("Language", "The app interface is currently available in English only. Channels themselves are in every Indian language their broadcasters provide.") { dialog = null }
        Dialog.Licenses -> Info(
            "Open-source licences",
            "Jetpack Compose, Material 3, AndroidX Media3 (ExoPlayer), Room, DataStore, Navigation, WorkManager, Lifecycle — Apache License 2.0\n" +
                "OkHttp — Apache License 2.0\nCoil — Apache License 2.0\nKotlin & kotlinx.coroutines — Apache License 2.0\n\n" +
                "Playlist data comes from public community projects (iptv-org, Free-TV/IPTV and others) under their own terms. Guide data from the configured XMLTV source.",
        ) { dialog = null }
        Dialog.Privacy -> Info(
            "Privacy",
            "NEXUS TV has no account, ads, analytics or tracking. Favourites, history and settings are stored only on this device. " +
                "The app connects to the playlist, stream and guide URLs you have enabled — those servers can see your IP address like any website.",
        ) { dialog = null }
        Dialog.Epg -> EpgDialog(p.epgUrl, onSave = { vm.epgUrl(it); toast("Loading guide…") }) { dialog = null }
        Dialog.Hidden -> HiddenDialog(hidden, vm::unhide, vm::unhideAll) { dialog = null }
        is Dialog.Confirm -> AlertDialog(
            onDismissRequest = { dialog = null },
            containerColor = c.surfaceRaised,
            title = { Text(d.title, color = c.textPrimary) },
            text = { Text(d.message, color = c.textSecondary) },
            confirmButton = { TextButton(onClick = { d.action(); dialog = null }) { Text("Confirm") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val c = NexusTheme.colors
    Column {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.accentStart, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun Nav(icon: ImageVector, title: String, subtitle: String? = null, tint: Color? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowContent(icon, title, subtitle, tint)
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }.padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { RowContent(icon, title, subtitle, null) }
        Spacer(Modifier.width(8.dp))
        Switch(checked, onChange, colors = nexusSwitchColors())
    }
}

@Composable
private fun RowContent(icon: ImageVector, title: String, subtitle: String?, tint: Color?) {
    val c = NexusTheme.colors
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background((tint ?: c.accentStart).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint ?: c.accentStart)
    }
    Spacer(Modifier.width(14.dp))
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = tint ?: c.textPrimary)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, onDismiss: () -> Unit) {
    val c = NexusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceRaised,
        title = { Text(title, color = c.textPrimary) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelect(value); onDismiss() }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(value == selected, { onSelect(value); onDismiss() })
                        Text(label, color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Info(title: String, message: String, onDismiss: () -> Unit) {
    val c = NexusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceRaised,
        title = { Text(title, color = c.textPrimary) },
        text = { Text(message, color = c.textSecondary) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@Composable
private fun EpgDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val c = NexusTheme.colors
    var url by remember { mutableStateOf(current) }
    val valid = url.startsWith("http://") || url.startsWith("https://")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceRaised,
        title = { Text("Guide (XMLTV) URL", color = c.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    url, { url = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = !valid,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = c.accentStart, unfocusedBorderColor = c.glassBorder,
                        focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, cursorColor = c.accentStart,
                    ),
                )
                Text("Plain .xml or gzipped .xml.gz. Programmes are matched to channels by tvg-id and name.", color = c.textMuted, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { url = DEFAULT_EPG_URL }) { Text("Use default India guide") }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(url); onDismiss() }) { Text("Save & load") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun HiddenDialog(hidden: List<Channel>, onUnhide: (String) -> Unit, onUnhideAll: () -> Unit, onDismiss: () -> Unit) {
    val c = NexusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceRaised,
        title = { Text("Hidden channels", color = c.textPrimary) },
        text = {
            if (hidden.isEmpty()) Text("No hidden channels. Long-press a channel and choose “Hide” to remove it from lists.", color = c.textSecondary)
            else LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(hidden, key = { it.key }) { ch ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChannelLogo(ch.name, ch.logo, Modifier.size(width = 52.dp, height = 32.dp), corner = 6.dp, innerPadding = 3.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(ch.name, color = c.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { onUnhide(ch.key) }) { Text("Show") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = if (hidden.isNotEmpty()) ({ TextButton(onClick = { onUnhideAll(); onDismiss() }) { Text("Show all") } }) else null,
    )
}
