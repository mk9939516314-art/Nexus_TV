package com.nexustv.player.ui.guide

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nexustv.player.AppContainer
import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.data.epg.EpgState
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.domain.model.GroupCount
import com.nexustv.player.domain.ChannelFilter
import com.nexustv.player.ui.common.Format
import com.nexustv.player.ui.common.categoryIcon
import com.nexustv.player.ui.common.nexusViewModel
import com.nexustv.player.ui.components.ChannelLogo
import com.nexustv.player.ui.components.CircleIconButton
import com.nexustv.player.ui.components.EmptyState
import com.nexustv.player.ui.components.NexusChip
import com.nexustv.player.ui.theme.NexusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

data class GuideRow(val channel: Channel, val programmes: List<ProgrammeEntity>)

data class GuideUiState(
    val loaded: Boolean = false,
    val rows: List<GuideRow> = emptyList(),
    val totalWithData: Int = 0,
    val categories: List<GroupCount> = emptyList(),
    val countries: List<GroupCount> = emptyList(),
    val category: String? = null,
    val country: String? = null,
    val epg: EpgState = EpgState(),
    val lastLoaded: Long? = null,
    val lastMessage: String? = null,
    val epgUrl: String = "",
)

class GuideViewModel(private val container: AppContainer) : ViewModel() {
    val windowStart: Long = (System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)).let { it - it % TimeUnit.MINUTES.toMillis(30) }
    val windowEnd: Long = windowStart + TimeUnit.HOURS.toMillis(14)

    private val category = MutableStateFlow<String?>(null)
    private val country = MutableStateFlow<String?>(null)

    val state: StateFlow<GuideUiState> = combine(
        container.channelRepository.visibleChannels,
        container.epgRepository.observeWindow(windowStart, windowEnd),
        combine(category, country) { a, b -> a to b },
        container.epgRepository.state,
        container.settings.settings,
    ) { channels, programmes, filters, epg, prefs ->
        val byChannel = programmes.groupBy { it.channelKey }
        val withData = channels.filter { byChannel.containsKey(it.key) }
        val filtered = withData.filter { ch ->
            (filters.first == null || ch.categories.contains(filters.first)) && (filters.second == null || ch.countries.contains(filters.second))
        }
        GuideUiState(
            loaded = true,
            rows = filtered.map { GuideRow(it, byChannel[it.key].orEmpty()) },
            totalWithData = withData.size,
            categories = ChannelFilter.categoryCounts(withData),
            countries = ChannelFilter.countryCounts(withData),
            category = filters.first,
            country = filters.second,
            epg = epg,
            lastLoaded = prefs.epgLastLoadedAt,
            lastMessage = prefs.epgLastMessage,
            epgUrl = prefs.epgUrl,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GuideUiState())

    init {
        viewModelScope.launch {
            if (container.isOnline.value && container.channelRepository.allChannels.first().isNotEmpty()) {
                container.epgRepository.loadIfStale()
            }
        }
    }

    fun load() { viewModelScope.launch { container.epgRepository.load() } }
    fun setCategory(v: String?) { category.value = v }
    fun setCountry(v: String?) { country.value = v }
}

private val HOUR_WIDTH: Dp = 240.dp
private val CHANNEL_COL: Dp = 110.dp
private val ROW_HEIGHT: Dp = 72.dp

@Composable
fun GuideScreen(onPlay: (String, String) -> Unit) {
    val vm = nexusViewModel { c, _ -> GuideViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = NexusTheme.colors
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selected by remember { mutableStateOf<Pair<Channel, ProgrammeEntity>?>(null) }
    val msPerHour = TimeUnit.HOURS.toMillis(1).toFloat()
    val totalWidth = HOUR_WIDTH * ((vm.windowEnd - vm.windowStart) / msPerHour)

    fun xFor(time: Long): Dp = HOUR_WIDTH * ((time - vm.windowStart) / msPerHour)
    fun scrollToTime(time: Long) {
        scope.launch {
            val px = with(density) { (xFor(time) - 40.dp).toPx() }.toInt().coerceAtLeast(0)
            scroll.animateScrollTo(px)
        }
    }

    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
    LaunchedEffect(state.rows.isNotEmpty()) { if (state.rows.isNotEmpty()) scrollToTime(System.currentTimeMillis()) }

    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TV Guide", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text(
                    when {
                        state.epg.loading -> "Loading guide data…"
                        state.lastLoaded != null -> (state.lastMessage ?: "Guide loaded") + " · ${Format.relative(state.lastLoaded)}"
                        else -> "Programme data from an XMLTV guide source"
                    },
                    style = MaterialTheme.typography.bodySmall, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.epg.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = c.accentStart)
            else CircleIconButton(Icons.Rounded.Refresh, "Reload guide", vm::load)
        }

        when {
            !state.loaded -> Unit
            state.totalWithData == 0 -> {
                val message = when {
                    state.epg.loading -> "Downloading and matching guide data to your channels. Large guides can take a minute."
                    state.epg.error != null -> state.epg.error!! + "\n\nYou can change the guide URL in Settings → Guide."
                    state.lastLoaded != null -> (state.lastMessage ?: "No programme information matched your channels.") +
                        " No schedules are shown rather than invented ones. Try another XMLTV URL in Settings."
                    else -> "No guide data has been loaded yet. NEXUS TV only shows real schedules from an XMLTV source — never generated ones."
                }
                EmptyState(
                    Icons.Rounded.CalendarMonth,
                    if (state.epg.loading) "Loading guide…" else "No guide data available",
                    message,
                    actionLabel = if (state.epg.loading) null else "Load guide",
                    onAction = vm::load,
                )
            }
            else -> {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { NexusChip("Now", false, { scrollToTime(System.currentTimeMillis()) }, icon = Icons.Rounded.Schedule) }
                    item { NexusChip("‹ 1h", false, { scope.launch { scroll.animateScrollTo((scroll.value - with(density) { HOUR_WIDTH.toPx() }).toInt().coerceAtLeast(0)) } }) }
                    item { NexusChip("1h ›", false, { scope.launch { scroll.animateScrollTo((scroll.value + with(density) { HOUR_WIDTH.toPx() }).toInt()) } }) }
                    item { NexusChip("All", state.category == null && state.country == null, { vm.setCategory(null); vm.setCountry(null) }) }
                    if (state.countries.size > 1) {
                        items(state.countries, key = { "gc_" + it.name }) { g ->
                            NexusChip(Countries.name(g.name), state.country == g.name, { vm.setCountry(if (state.country == g.name) null else g.name) }, icon = Icons.Rounded.Public)
                        }
                    }
                    items(state.categories, key = { "gk_" + it.name }) { g ->
                        NexusChip(g.name, state.category == g.name, { vm.setCategory(if (state.category == g.name) null else g.name) }, icon = categoryIcon(g.name), count = g.count)
                    }
                }
                Spacer(Modifier.height(10.dp))
                TimeHeader(vm.windowStart, vm.windowEnd, totalWidth, scroll, ::xFor)
                LazyColumn(contentPadding = PaddingValues(bottom = 120.dp), modifier = Modifier.fillMaxSize()) {
                    items(state.rows, key = { it.channel.key }) { row ->
                        GuideRowView(row, now, totalWidth, scroll, ::xFor, onChannel = { onPlay(row.channel.key, "all") }, onProgramme = { selected = row.channel to it })
                    }
                }
            }
        }
    }

    selected?.let { (ch, p) ->
        AlertDialog(
            onDismissRequest = { selected = null },
            containerColor = c.surfaceRaised,
            title = { Text(p.title, color = c.textPrimary) },
            text = {
                Column {
                    Text("${ch.name} · ${Format.clock(p.start)} – ${Format.clock(p.stop)}", color = c.accentStart, style = MaterialTheme.typography.labelLarge)
                    p.category?.let { Text(it, color = c.textMuted, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(8.dp))
                    Text(p.description ?: "No description provided by the guide.", color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null; onPlay(ch.key, "all") }) { Text("Watch channel") } },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun TimeHeader(start: Long, end: Long, totalWidth: Dp, scroll: ScrollState, xFor: (Long) -> Dp) {
    val c = NexusTheme.colors
    Row(Modifier.fillMaxWidth().height(28.dp)) {
        Spacer(Modifier.width(CHANNEL_COL))
        Box(Modifier.weight(1f).horizontalScroll(scroll)) {
            Box(Modifier.width(totalWidth).fillMaxHeight()) {
                var t = start
                val step = TimeUnit.MINUTES.toMillis(30)
                while (t < end) {
                    Text(
                        Format.clock(t), style = MaterialTheme.typography.labelMedium, color = c.textMuted,
                        modifier = Modifier.offset(x = xFor(t) + 6.dp).padding(top = 4.dp),
                    )
                    t += step
                }
            }
        }
    }
}

@Composable
private fun GuideRowView(
    row: GuideRow,
    now: Long,
    totalWidth: Dp,
    scroll: ScrollState,
    xFor: (Long) -> Dp,
    onChannel: () -> Unit,
    onProgramme: (ProgrammeEntity) -> Unit,
) {
    val c = NexusTheme.colors
    Row(Modifier.fillMaxWidth().height(ROW_HEIGHT).padding(vertical = 3.dp)) {
        Column(
            Modifier.width(CHANNEL_COL).fillMaxHeight().padding(start = 12.dp, end = 6.dp).clip(RoundedCornerShape(12.dp)).background(c.surface).clickable(onClick = onChannel).padding(6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ChannelLogo(row.channel.name, row.channel.logo, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = 8.dp, innerPadding = 4.dp)
        }
        Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
            Box(Modifier.width(totalWidth).fillMaxHeight()) {
                row.programmes.forEach { p ->
                    val startX = xFor(p.start).coerceAtLeast(0.dp)
                    val endX = xFor(p.stop).coerceAtMost(totalWidth)
                    val width = (endX - startX).coerceAtLeast(2.dp)
                    val live = now in p.start until p.stop
                    val shape = RoundedCornerShape(10.dp)
                    Column(
                        Modifier
                            .offset(x = startX)
                            .width(width)
                            .fillMaxHeight()
                            .padding(end = 3.dp)
                            .clip(shape)
                            .background(if (live) c.surfaceHigh else c.surfaceRaised)
                            .then(if (live) Modifier.border(1.dp, c.accentStart.copy(alpha = 0.7f), shape) else Modifier)
                            .clickable { onProgramme(p) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(p.title, style = MaterialTheme.typography.titleSmall, color = if (live) c.textPrimary else c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${Format.clock(p.start)} – ${Format.clock(p.stop)}", style = MaterialTheme.typography.labelMedium, color = if (live) c.accentStart else c.textMuted, maxLines = 1)
                    }
                }
                if (now in 0..Long.MAX_VALUE) {
                    val nowX = xFor(now)
                    if (nowX > 0.dp && nowX < totalWidth) {
                        Box(Modifier.offset(x = nowX).width(2.dp).fillMaxHeight().background(c.live))
                    }
                }
            }
        }
    }
}
