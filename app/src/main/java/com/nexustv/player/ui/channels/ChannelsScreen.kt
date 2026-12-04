package com.nexustv.player.ui.channels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.domain.model.SortMode
import com.nexustv.player.domain.model.ViewMode
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.categoryIcon
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.ChannelActionsSheet
import com.nexustv.player.ui.components.ChannelListItem
import com.nexustv.player.ui.components.ChannelTile
import com.nexustv.player.ui.components.CircleIconButton
import com.nexustv.player.ui.components.EmptyState
import com.nexustv.player.ui.components.NexusChip
import com.nexustv.player.ui.components.Shimmer
import com.nexustv.player.ui.theme.NexusTheme

@Composable
fun ChannelsScreen(
    focusSearch: Boolean,
    onPlay: (key: String, ctx: String) -> Unit,
) {
    val vm = nexusViewModel { c, s -> ChannelsViewModel(c, s) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    var sheetChannel by remember { mutableStateOf<Channel?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var countryMenu by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var autoFocused by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(focusSearch) {
        if (focusSearch && !autoFocused) {
            autoFocused = true
            runCatching { focusRequester.requestFocus() }
        }
    }

    val ctx = when {
        state.filters.favoritesOnly -> "fav"
        state.filters.category != null -> "cat:" + state.filters.category
        state.filters.country != null -> "country:" + state.filters.country
        else -> "all"
    }

    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
        // Header
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Live Channels", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text(
                    "${Format.count(state.channels.size)} of ${Format.count(state.total)} channels",
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted,
                )
            }
            Box {
                CircleIconButton(Icons.Rounded.SwapVert, "Sort", { sortMenu = true })
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    SortMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            onClick = { vm.setSort(mode); sortMenu = false },
                            leadingIcon = { if (mode == state.sort) Icon(Icons.Rounded.CheckCircle, null, tint = c.accentStart) },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            CircleIconButton(
                if (state.viewMode == ViewMode.GRID) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                "Toggle view",
                { vm.setViewMode(if (state.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID) },
            )
        }

        // Search
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(c.surfaceRaised)
                .border(1.dp, c.glassBorder, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = c.textMuted)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (state.filters.text.isEmpty()) {
                    Text("Search channel, category or country", style = MaterialTheme.typography.bodyLarge, color = c.textMuted)
                }
                BasicTextField(
                    value = state.filters.text,
                    onValueChange = vm::setText,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textPrimary),
                    cursorBrush = SolidColor(c.accentStart),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            if (state.filters.text.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close, "Clear",
                    Modifier.size(22.dp).clip(RoundedCornerShape(50)).background(c.surfaceHigh).clickable { vm.setText("") }.padding(3.dp),
                    tint = c.textSecondary,
                )
            }
        }

        // Filters
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                NexusChip(
                    "All", selected = state.filters.category == null && !state.filters.favoritesOnly && !state.onlyWorking && state.filters.country == null,
                    onClick = { vm.clearFilters(); vm.setOnlyWorking(false) },
                )
            }
            item { NexusChip("My List", state.filters.favoritesOnly, { vm.setFavoritesOnly(!state.filters.favoritesOnly) }, icon = Icons.Rounded.Favorite) }
            item { NexusChip("Check passed", state.onlyWorking, { vm.setOnlyWorking(!state.onlyWorking) }, icon = Icons.Rounded.CheckCircle) }
            if (state.countries.size > 1 || state.filters.country != null) {
                item {
                    Box {
                        NexusChip(
                            state.filters.country?.let { Countries.name(it) } ?: "Country",
                            state.filters.country != null, { countryMenu = true }, icon = Icons.Rounded.Public,
                        )
                        DropdownMenu(expanded = countryMenu, onDismissRequest = { countryMenu = false }) {
                            DropdownMenuItem(text = { Text("All countries") }, onClick = { vm.setCountry(null); countryMenu = false })
                            state.countries.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text("${Countries.name(g.name)} (${g.count})") },
                                    onClick = { vm.setCountry(g.name); countryMenu = false },
                                )
                            }
                        }
                    }
                }
            }
            items(state.categories, key = { "c_" + it.name }) { g ->
                NexusChip(
                    g.name, state.filters.category == g.name,
                    { vm.setCategory(if (state.filters.category == g.name) null else g.name) },
                    icon = categoryIcon(g.name), count = g.count,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        when {
            !state.loaded -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(5) { Shimmer(Modifier.fillMaxWidth().height(84.dp)) }
            }
            state.total == 0 -> EmptyState(
                Icons.Rounded.SearchOff, "No channels loaded",
                if (state.refreshing) "Your playlists are downloading — channels will appear in a moment." else "Refresh your playlists to load channels.",
                actionLabel = if (state.refreshing) null else "Refresh", onAction = vm::refresh,
            )
            state.channels.isEmpty() -> EmptyState(
                Icons.Rounded.SearchOff, "No channels found",
                "Nothing matches your search and filters. Try another name or clear the filters.",
                actionLabel = "Clear filters", onAction = { vm.clearFilters(); vm.setText(""); vm.setOnlyWorking(false) },
            )
            state.viewMode == ViewMode.GRID -> LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.channels, key = { it.key }) { ch ->
                    ChannelTile(ch, onClick = { onPlay(ch.key, ctx) }, onLongClick = { sheetChannel = ch })
                }
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.channels, key = { it.key }) { ch ->
                    ChannelListItem(ch, onClick = { onPlay(ch.key, ctx) }, onLongClick = { sheetChannel = ch })
                }
            }
        }
    }

    sheetChannel?.let { ch ->
        ChannelActionsSheet(
            channel = ch,
            onDismiss = { sheetChannel = null },
            onPlay = { onPlay(ch.key, ctx) },
            onToggleFavorite = { vm.toggleFavorite(ch.key) },
            onHide = { vm.hide(ch.key) },
            onCheck = { vm.check(ch.key) },
        )
    }
}
