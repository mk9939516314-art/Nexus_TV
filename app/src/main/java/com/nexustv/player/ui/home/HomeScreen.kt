package com.nexustv.player.ui.home

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.categoryIcon
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.ChannelActionsSheet
import com.nexustv.player.ui.components.ChannelLogo
import com.nexustv.player.ui.components.ChannelRailCard
import com.nexustv.player.ui.components.ChannelTile
import com.nexustv.player.ui.components.CircleIconButton
import com.nexustv.player.ui.components.EmptyState
import com.nexustv.player.ui.components.GhostButton
import com.nexustv.player.ui.components.GlassCard
import com.nexustv.player.ui.components.GradientButton
import com.nexustv.player.ui.components.InfoPill
import com.nexustv.player.ui.components.LiveBadge
import com.nexustv.player.ui.components.NexusWordmark
import com.nexustv.player.ui.components.SectionHeader
import com.nexustv.player.ui.components.Shimmer
import com.nexustv.player.ui.components.StatusDot
import com.nexustv.player.ui.components.statusText
import com.nexustv.player.ui.theme.NexusTheme

@Composable
fun HomeScreen(
    onPlay: (key: String, ctx: String) -> Unit,
    onBrowse: (category: String?, country: String?) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onSources: () -> Unit,
    onMyList: () -> Unit,
) {
    val vm = nexusViewModel { c, _ -> HomeViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    var sheetChannel by remember { mutableStateOf<Channel?>(null) }

    Box(Modifier.fillMaxSize().background(c.background)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 120.dp),
        ) {
            item { TopBar(state.isOnline, onSearch, onSettings) }
            item { StatusStrip(state, onRetry = vm::refresh, onSources = onSources) }

            if (!state.loaded || (state.totalChannels == 0 && state.status.refreshing)) {
                item { LoadingSkeleton() }
            } else if (state.totalChannels == 0) {
                item {
                    EmptyState(
                        icon = if (state.isOnline) Icons.Rounded.ErrorOutline else Icons.Rounded.CloudOff,
                        title = if (state.isOnline) "No channels yet" else "You're offline",
                        message = if (state.isOnline) {
                            if (state.status.failedSources.isNotEmpty()) "The playlist sources couldn't be loaded: ${state.status.failedSources.joinToString()}. Try again or check your sources."
                            else "No Indian channels were found in the enabled sources. Refresh or enable more sources."
                        } else "Connect to the internet to download the channel list for the first time.",
                        actionLabel = "Refresh playlists",
                        onAction = vm::refresh,
                        secondaryLabel = "Manage sources",
                        onSecondary = onSources,
                    )
                }
            } else {
                state.hero?.let { hero ->
                    item {
                        HeroCard(hero, onWatch = { onPlay(hero.key, "all") }, onFavorite = { vm.toggleFavorite(hero.key) })
                    }
                }

                if (state.continueWatching.isNotEmpty()) {
                    item { SectionHeader(modifier = Modifier.padding(top = 28.dp), title = "Continue Watching") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(state.continueWatching, key = { "cw_" + it.channel.key }) { w ->
                                ChannelRailCard(
                                    w.channel, "Watched ${Format.relative(w.lastWatchedAt)}",
                                    onClick = { onPlay(w.channel.key, "recent") }, onLongClick = { sheetChannel = w.channel }, large = true,
                                )
                            }
                        }
                    }
                }

                item { SectionHeader(modifier = Modifier.padding(top = 20.dp), title = "My List", actionLabel = "Manage", onAction = onMyList) }
                item {
                    if (state.favourites.isEmpty()) {
                        GlassCard(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.FavoriteBorder, null, tint = c.accentStart)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "Long-press any channel and choose “Add to My List” to keep your favourites here.",
                                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                                )
                            }
                        }
                    } else {
                        Rail(state.favourites, "fav", onPlay) { sheetChannel = it }
                    }
                }

                if (state.recent.isNotEmpty()) {
                    item { SectionHeader(modifier = Modifier.padding(top = 12.dp), title = "Recently Watched", actionLabel = "History", onAction = onMyList) }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(state.recent, key = { "rw_" + it.channel.key }) { w ->
                                ChannelRailCard(w.channel, Format.relative(w.lastWatchedAt), onClick = { onPlay(w.channel.key, "recent") }, onLongClick = { sheetChannel = w.channel })
                            }
                        }
                    }
                }

                if (state.verified.isNotEmpty()) {
                    item { SectionHeader(modifier = Modifier.padding(top = 12.dp), title = "Ready to Watch", subtitle = "Streams that passed a recent live check") }
                    item { Rail(state.verified, "all", onPlay) { sheetChannel = it } }
                }

                if (state.widelyAvailable.isNotEmpty()) {
                    item { SectionHeader(modifier = Modifier.padding(top = 12.dp), title = "Widely Available", subtitle = "Found in 2+ playlists — more backup streams") }
                    item { Rail(state.widelyAvailable, "all", onPlay) { sheetChannel = it } }
                }

                if (state.categories.isNotEmpty()) {
                    item { SectionHeader(modifier = Modifier.padding(top = 12.dp), title = "Categories", subtitle = "From playlist metadata") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(state.categories, key = { "cat_" + it.name }) { g ->
                                CategoryTile(g.name, g.count) { onBrowse(g.name, null) }
                            }
                        }
                    }
                }

                if (state.countries.isNotEmpty()) {
                    item { SectionHeader(modifier = Modifier.padding(top = 12.dp), title = "Countries") }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(state.countries, key = { "cty_" + it.name }) { g ->
                                CountryTile(g.name, g.count) { onBrowse(null, g.name) }
                            }
                        }
                    }
                }

                item {
                    SectionHeader(modifier = Modifier.padding(top = 12.dp), title = "All Channels", subtitle = "${Format.count(state.totalChannels)} channels", actionLabel = "See all", onAction = { onBrowse(null, null) })
                }
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.allPreview.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { ch ->
                                    ChannelTile(ch, onClick = { onPlay(ch.key, "all") }, onLongClick = { sheetChannel = ch }, modifier = Modifier.weight(1f))
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        GhostButton("Browse all ${Format.count(state.totalChannels)} channels", { onBrowse(null, null) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.LiveTv)
                    }
                }
            }
        }
    }

    sheetChannel?.let { ch ->
        ChannelActionsSheet(
            channel = ch,
            onDismiss = { sheetChannel = null },
            onPlay = { onPlay(ch.key, "all") },
            onToggleFavorite = { vm.toggleFavorite(ch.key) },
            onHide = { vm.hide(ch.key) },
            onCheck = { vm.check(ch.key) },
        )
    }
}

@Composable
private fun TopBar(online: Boolean, onSearch: () -> Unit, onSettings: () -> Unit) {
    val c = NexusTheme.colors
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NexusWordmark()
        Spacer(Modifier.width(10.dp))
        InfoPill(
            if (online) "Online" else "Offline",
            icon = if (online) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
            color = if (online) c.success else c.warning,
        )
        Spacer(Modifier.weight(1f))
        CircleIconButton(Icons.Rounded.Search, "Search", onSearch)
        Spacer(Modifier.width(8.dp))
        CircleIconButton(Icons.Rounded.Settings, "Settings", onSettings)
    }
}

@Composable
private fun StatusStrip(state: HomeUiState, onRetry: () -> Unit, onSources: () -> Unit) {
    val c = NexusTheme.colors
    val s = state.status
    val (text, color) = when {
        s.refreshing -> "Updating channels… ${s.progressDone}/${s.progressTotal} sources" to c.accentStart
        !state.isOnline && state.totalChannels > 0 -> "Offline — showing saved channels" to c.warning
        s.failedSources.isNotEmpty() -> "${s.failedSources.size} source${if (s.failedSources.size == 1) "" else "s"} failed · tap to review" to c.warning
        state.totalChannels > 0 -> "${Format.count(state.totalChannels)} channels · ${s.enabledSources} sources · updated ${Format.relative(s.lastUpdated)}" to c.textMuted
        else -> return
    }
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = if (s.failedSources.isNotEmpty()) onSources else onRetry)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (s.refreshing) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accentStart)
        } else {
            Icon(Icons.Rounded.Refresh, "Refresh", Modifier.size(16.dp), tint = color)
        }
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HeroCard(channel: Channel, onWatch: () -> Unit, onFavorite: () -> Unit) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .fillMaxWidth()
            .aspectRatio(0.95f)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.glassBorder, shape),
    ) {
        // Ambient glow built from the channel's own artwork.
        if (!channel.logo.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(60.dp),
                alpha = 0.55f,
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.radialGradient(listOf(c.accentEnd.copy(alpha = 0.35f), Color.Transparent), radius = 900f)
            )
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, c.background.copy(alpha = 0.6f), c.background.copy(alpha = 0.95f)))
            )
        )
        Column(Modifier.matchParentSize().padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InfoPill("FEATURED", color = c.accentStart)
                Spacer(Modifier.width(8.dp))
                LiveBadge()
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ChannelLogo(channel.name, channel.logo, Modifier.width(190.dp).aspectRatio(16f / 10f), corner = 22.dp, innerPadding = 22.dp)
            }
            Spacer(Modifier.weight(1f))
            Text(channel.name, style = MaterialTheme.typography.displaySmall, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                channel.categories.firstOrNull()?.let {
                    InfoPill(it, icon = categoryIcon(it))
                    Spacer(Modifier.width(8.dp))
                }
                channel.countries.firstOrNull()?.let {
                    InfoPill(Countries.name(it), icon = Icons.Rounded.Public)
                    Spacer(Modifier.width(8.dp))
                }
                if (channel.sourceCount > 1) InfoPill("${channel.sourceCount} sources", icon = Icons.Rounded.Layers)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(channel.status)
                Spacer(Modifier.width(6.dp))
                Text(statusText(channel.status, channel.lastCheckedAt), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradientButton("Watch Now", onWatch, Modifier.weight(1f), icon = Icons.Rounded.PlayArrow)
                Spacer(Modifier.width(10.dp))
                CircleIconButton(
                    if (channel.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "My List", onFavorite, size = 48.dp,
                    tint = if (channel.isFavorite) c.live else c.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun Rail(channels: List<Channel>, ctx: String, onPlay: (String, String) -> Unit, onLong: (Channel) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(channels, key = { ctx + "_" + it.key }) { ch ->
            ChannelRailCard(ch, null, onClick = { onPlay(ch.key, ctx) }, onLongClick = { onLong(ch) })
        }
    }
}

@Composable
private fun CategoryTile(name: String, count: Int, onClick: () -> Unit) {
    val c = NexusTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .width(128.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(c.accentStart.copy(alpha = 0.22f), c.accentEnd.copy(alpha = 0.12f))))
            .border(1.dp, c.glassBorder, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Icon(categoryIcon(name), null, Modifier.size(26.dp), tint = c.textPrimary)
        Spacer(Modifier.height(18.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${Format.count(count)} channels", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

@Composable
private fun CountryTile(code: String, count: Int, onClick: () -> Unit) {
    val c = NexusTheme.colors
    GlassCard(onClick = onClick, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Public, null, Modifier.size(20.dp), tint = c.accentStart)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(Countries.name(code), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text("${Format.count(count)} channels", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
        }
    }
}

@Composable
private fun LoadingSkeleton() {
    Column(Modifier.padding(20.dp)) {
        Shimmer(Modifier.fillMaxWidth().aspectRatio(0.95f), RoundedCornerShape(26.dp))
        Spacer(Modifier.height(24.dp))
        Shimmer(Modifier.width(160.dp).height(20.dp), RoundedCornerShape(6.dp))
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { Shimmer(Modifier.weight(1f).aspectRatio(16f / 10f)) }
        }
        Spacer(Modifier.height(16.dp))
        Text("Loading channels from your playlist sources…", style = MaterialTheme.typography.bodySmall, color = NexusTheme.colors.textMuted)
    }
}
