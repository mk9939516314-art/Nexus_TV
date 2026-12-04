package com.nexustv.player.ui.channels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexustv.player.AppContainer
import com.nexustv.player.domain.ChannelFilter
import com.nexustv.player.domain.ChannelQuery
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.GroupCount
import com.nexustv.player.domain.model.SortMode
import com.nexustv.player.domain.model.ViewMode
import com.nexustv.player.data.repo.RefreshState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChannelFilters(
    val text: String = "",
    val category: String? = null,
    val country: String? = null,
    val favoritesOnly: Boolean = false,
)

data class ChannelsUiState(
    val loaded: Boolean = false,
    val channels: List<Channel> = emptyList(),
    val total: Int = 0,
    val filters: ChannelFilters = ChannelFilters(),
    val categories: List<GroupCount> = emptyList(),
    val countries: List<GroupCount> = emptyList(),
    val sort: SortMode = SortMode.NAME,
    val viewMode: ViewMode = ViewMode.GRID,
    val onlyWorking: Boolean = false,
    val refreshing: Boolean = false,
)

class ChannelsViewModel(private val container: AppContainer, savedState: SavedStateHandle) : ViewModel() {

    private val repo = container.channelRepository

    private val filters = MutableStateFlow(
        ChannelFilters(
            category = savedState.get<String>("category")?.takeIf { it.isNotBlank() },
            country = savedState.get<String>("country")?.takeIf { it.isNotBlank() },
        )
    )

    val state: StateFlow<ChannelsUiState> = combine(
        repo.visibleChannels,
        filters,
        container.settings.settings,
        repo.refreshState,
    ) { channels, f, prefs, refresh ->
        val result = ChannelFilter.apply(
            channels,
            ChannelQuery(f.text, f.category, f.country, f.favoritesOnly, prefs.onlyWorking, prefs.sortMode),
        )
        ChannelsUiState(
            loaded = true,
            channels = result,
            total = channels.size,
            filters = f,
            categories = ChannelFilter.categoryCounts(channels),
            countries = ChannelFilter.countryCounts(channels),
            sort = prefs.sortMode,
            viewMode = prefs.viewMode,
            onlyWorking = prefs.onlyWorking,
            refreshing = refresh is RefreshState.Running,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChannelsUiState())

    fun setText(text: String) = filters.update { it.copy(text = text) }
    fun setCategory(category: String?) = filters.update { it.copy(category = category) }
    fun setCountry(country: String?) = filters.update { it.copy(country = country) }
    fun setFavoritesOnly(v: Boolean) = filters.update { it.copy(favoritesOnly = v) }
    fun clearFilters() = filters.update { ChannelFilters(text = it.text) }

    fun setSort(mode: SortMode) { viewModelScope.launch { container.settings.setSortMode(mode) } }
    fun setViewMode(mode: ViewMode) { viewModelScope.launch { container.settings.setViewMode(mode) } }
    fun setOnlyWorking(v: Boolean) { viewModelScope.launch { container.settings.setOnlyWorking(v) } }

    fun toggleFavorite(key: String) { viewModelScope.launch { repo.toggleFavorite(key) } }
    fun hide(key: String) { viewModelScope.launch { repo.setHidden(key, true) } }
    fun check(key: String) = repo.startHealthCheck(listOf(key))
    fun refresh() = repo.refreshInBackground()
}
