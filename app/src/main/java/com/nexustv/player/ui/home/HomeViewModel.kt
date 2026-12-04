package com.nexustv.player.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexustv.player.AppContainer
import com.nexustv.player.data.db.HistoryEntity
import com.nexustv.player.data.db.SourceEntity
import com.nexustv.player.data.repo.ChannelRepository
import com.nexustv.player.data.repo.RefreshState
import com.nexustv.player.domain.ChannelFilter
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.GroupCount
import com.nexustv.player.domain.model.StreamStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class WatchedChannel(val channel: Channel, val lastWatchedAt: Long, val totalWatchMs: Long)

data class PlaylistStatus(
    val refreshing: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val lastUpdated: Long? = null,
    val failedSources: List<String> = emptyList(),
    val enabledSources: Int = 0,
)

data class HomeUiState(
    val loaded: Boolean = false,
    val isOnline: Boolean = true,
    val hero: Channel? = null,
    val continueWatching: List<WatchedChannel> = emptyList(),
    val recent: List<WatchedChannel> = emptyList(),
    val favourites: List<Channel> = emptyList(),
    val widelyAvailable: List<Channel> = emptyList(),
    val verified: List<Channel> = emptyList(),
    val allPreview: List<Channel> = emptyList(),
    val categories: List<GroupCount> = emptyList(),
    val countries: List<GroupCount> = emptyList(),
    val totalChannels: Int = 0,
    val status: PlaylistStatus = PlaylistStatus(),
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val repo: ChannelRepository = container.channelRepository

    val state: StateFlow<HomeUiState> = combine(
        repo.visibleChannels,
        repo.history,
        repo.sources,
        repo.refreshState,
        container.isOnline,
    ) { channels, history, sources, refresh, online ->
        build(channels, history, sources, refresh, online)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private fun build(
        channels: List<Channel>,
        history: List<HistoryEntity>,
        sources: List<SourceEntity>,
        refresh: RefreshState,
        online: Boolean,
    ): HomeUiState {
        val byKey = channels.associateBy { it.key }
        val watched = history.mapNotNull { h -> byKey[h.channelKey]?.let { WatchedChannel(it, h.lastWatchedAt, h.totalWatchMs) } }
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(48)
        val continueWatching = watched.filter { it.lastWatchedAt >= cutoff }.take(3)
        val recent = watched.filterNot { w -> continueWatching.any { it.channel.key == w.channel.key } }.take(15)

        val enabled = sources.filter { it.enabled }
        val verified = channels.filter { it.status == StreamStatus.WORKING }

        // Featured: rotates daily among channels whose stream passed a check (falls back to any with a logo).
        val heroPool = verified.filter { !it.logo.isNullOrBlank() }.ifEmpty { channels.filter { !it.logo.isNullOrBlank() } }.ifEmpty { channels }
        val hero = if (heroPool.isEmpty()) null else heroPool[(LocalDate.now().toEpochDay() % heroPool.size).toInt()]

        return HomeUiState(
            loaded = true,
            isOnline = online,
            hero = hero,
            continueWatching = continueWatching,
            recent = recent,
            favourites = channels.filter { it.isFavorite }.sortedBy { it.favoriteOrder },
            widelyAvailable = channels.filter { it.sourceCount >= 2 }
                .sortedWith(compareByDescending<Channel> { it.sourceCount }.thenBy { it.status != StreamStatus.WORKING }.thenBy { it.name })
                .take(20),
            verified = verified.take(20),
            allPreview = channels.take(12),
            categories = ChannelFilter.categoryCounts(channels),
            countries = ChannelFilter.countryCounts(channels),
            totalChannels = channels.size,
            status = PlaylistStatus(
                refreshing = refresh is RefreshState.Running,
                progressDone = (refresh as? RefreshState.Running)?.done ?: 0,
                progressTotal = (refresh as? RefreshState.Running)?.total ?: 0,
                lastUpdated = enabled.mapNotNull { it.lastSuccessAt }.maxOrNull(),
                failedSources = enabled.filter { it.lastStatus == ChannelRepository.STATUS_ERROR }.map { it.name },
                enabledSources = enabled.size,
            ),
        )
    }

    fun refresh() = repo.refreshInBackground(force = false)

    fun toggleFavorite(key: String) { viewModelScope.launch { repo.toggleFavorite(key) } }
    fun hide(key: String) { viewModelScope.launch { repo.setHidden(key, true) } }
    fun check(key: String) = repo.startHealthCheck(listOf(key))
}
