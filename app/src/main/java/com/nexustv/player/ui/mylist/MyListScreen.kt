package com.nexustv.player.ui.mylist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nexustv.player.AppContainer
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.ChannelListItem
import com.nexustv.player.ui.components.CircleIconButton
import com.nexustv.player.ui.components.EmptyState
import com.nexustv.player.ui.components.NexusChip
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryItem(val channel: Channel, val lastWatchedAt: Long, val totalWatchMs: Long, val count: Int)

data class MyListUiState(
    val loaded: Boolean = false,
    val favorites: List<Channel> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
)

class MyListViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.channelRepository

    val state: StateFlow<MyListUiState> = combine(repo.visibleChannels, repo.history) { channels, history ->
        val byKey = channels.associateBy { it.key }
        MyListUiState(
            loaded = true,
            favorites = channels.filter { it.isFavorite }.sortedWith(compareBy<Channel> { it.favoriteOrder }.thenBy { it.name.lowercase() }),
            history = history.mapNotNull { h -> byKey[h.channelKey]?.let { HistoryItem(it, h.lastWatchedAt, h.totalWatchMs, h.watchCount) } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MyListUiState())

    fun move(key: String, dir: Int) { viewModelScope.launch { repo.moveFavorite(key, dir) } }
    fun remove(key: String) { viewModelScope.launch { repo.toggleFavorite(key) } }
    fun clearHistory() { viewModelScope.launch { repo.clearHistory() } }
}

@Composable
fun MyListScreen(onPlay: (String, String) -> Unit, onBrowse: () -> Unit) {
    val vm = nexusViewModel { c, _ -> MyListViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    var tab by rememberSaveable { mutableStateOf(0) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("My List", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text("${state.favorites.size} favourites · ${state.history.size} recently watched", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            if (tab == 1 && state.history.isNotEmpty()) CircleIconButton(Icons.Rounded.DeleteSweep, "Clear history", { confirmClear = true })
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusChip("Favourites", tab == 0, { tab = 0 }, icon = Icons.Rounded.Favorite, count = state.favorites.size)
            NexusChip("History", tab == 1, { tab = 1 }, icon = Icons.Rounded.History, count = state.history.size)
        }
        if (!state.loaded) return@Column
        if (tab == 0) {
            if (state.favorites.isEmpty()) {
                EmptyState(
                    Icons.Rounded.HeartBroken, "No favourites yet",
                    "Long-press any channel and choose “Add to My List”, or tap the heart in the player. Your list order is kept here.",
                    actionLabel = "Browse channels", onAction = onBrowse,
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(state.favorites, key = { _, ch -> ch.key }) { index, ch ->
                        ChannelListItem(
                            ch, onClick = { onPlay(ch.key, "fav") }, onLongClick = { vm.remove(ch.key) },
                            modifier = Modifier.animateItem(),
                            trailing = {
                                Row {
                                    CircleIconButton(Icons.Rounded.KeyboardArrowUp, "Move up", { vm.move(ch.key, -1) }, size = 34.dp, tint = if (index == 0) c.textMuted else null)
                                    Spacer(Modifier.width(6.dp))
                                    CircleIconButton(Icons.Rounded.KeyboardArrowDown, "Move down", { vm.move(ch.key, 1) }, size = 34.dp, tint = if (index == state.favorites.lastIndex) c.textMuted else null)
                                    Spacer(Modifier.width(6.dp))
                                    CircleIconButton(Icons.Rounded.Favorite, "Remove from My List", { vm.remove(ch.key) }, size = 34.dp, tint = c.live)
                                }
                            },
                        )
                    }
                }
            }
        } else {
            if (state.history.isEmpty()) {
                EmptyState(Icons.Rounded.History, "Nothing watched yet", "Channels you play show up here with your total watch time.", actionLabel = "Browse channels", onAction = onBrowse)
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(state.history, key = { _, h -> h.channel.key }) { _, h ->
                        ChannelListItem(
                            h.channel, onClick = { onPlay(h.channel.key, "recent") }, onLongClick = {},
                            modifier = Modifier.animateItem(),
                            trailing = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(Format.relative(h.lastWatchedAt), style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                                    Text(Format.watchTime(h.totalWatchMs), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = c.surfaceRaised,
            title = { Text("Clear watch history?", color = c.textPrimary) },
            text = { Text("Recently watched and Continue Watching will be emptied. Favourites stay.", color = c.textSecondary) },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearHistory() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}
