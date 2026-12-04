package com.nexustv.player.data.repo

import androidx.room.withTransaction
import com.nexustv.player.data.db.ChannelEntity
import com.nexustv.player.data.db.ChannelRow
import com.nexustv.player.data.db.Csv
import com.nexustv.player.data.db.HistoryEntity
import com.nexustv.player.data.db.NexusDatabase
import com.nexustv.player.data.db.SourceEntity
import com.nexustv.player.data.db.StreamEntity
import com.nexustv.player.data.db.StreamHealthEntity
import com.nexustv.player.data.db.UserStateEntity
import com.nexustv.player.data.network.FetchResult
import com.nexustv.player.data.network.PlaylistFetcher
import com.nexustv.player.data.network.StreamHealthChecker
import com.nexustv.player.data.network.StreamProbe
import com.nexustv.player.data.parser.ChannelMerger
import com.nexustv.player.data.parser.M3uEntry
import com.nexustv.player.data.parser.MergeInput
import com.nexustv.player.data.parser.MetadataExtractor
import com.nexustv.player.data.parser.RegionFilter
import com.nexustv.player.data.settings.SettingsRepository
import com.nexustv.player.data.source.DefaultSources
import com.nexustv.player.data.source.SourceScope
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.Countries
import com.nexustv.player.domain.model.StreamInfo
import com.nexustv.player.domain.model.StreamStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

sealed interface RefreshState {
    data object Idle : RefreshState
    data class Running(val done: Int, val total: Int) : RefreshState
}

sealed interface HealthCheckState {
    data object Idle : HealthCheckState
    data class Running(val done: Int, val total: Int) : HealthCheckState
}

data class RefreshSummary(
    val updated: Int,
    val notModified: Int,
    val failed: Int,
    val channelCount: Int,
    val messages: List<String>,
    val finishedAt: Long,
)

data class HealthSummary(val checked: Int, val working: Int, val broken: Int, val finishedAt: Long)

class ChannelRepository(
    private val db: NexusDatabase,
    private val fetcher: PlaylistFetcher,
    private val checker: StreamHealthChecker,
    private val settings: SettingsRepository,
    private val appScope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    /** When set, replaces the region filter: only entries this accepts are stored (TV line-up mode). */
    private val entryFilter: ((M3uEntry) -> Boolean)? = null,
) {
    private val sourceDao = db.sourceDao()
    private val streamDao = db.streamDao()
    private val healthDao = db.healthDao()
    private val channelDao = db.channelDao()
    private val userDao = db.userStateDao()
    private val historyDao = db.historyDao()

    private val refreshMutex = Mutex()
    private val healthMutex = Mutex()
    private var healthJob: Job? = null

    private val _refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
    val refreshState: StateFlow<RefreshState> = _refreshState.asStateFlow()

    private val _healthState = MutableStateFlow<HealthCheckState>(HealthCheckState.Idle)
    val healthState: StateFlow<HealthCheckState> = _healthState.asStateFlow()

    private val _lastRefresh = MutableStateFlow<RefreshSummary?>(null)
    val lastRefresh: StateFlow<RefreshSummary?> = _lastRefresh.asStateFlow()

    private val _lastHealth = MutableStateFlow<HealthSummary?>(null)
    val lastHealth: StateFlow<HealthSummary?> = _lastHealth.asStateFlow()

    val allChannels: Flow<List<Channel>> = channelDao.observeRows()
        .map { rows -> rows.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)
        .shareIn(appScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    val visibleChannels: Flow<List<Channel>> = allChannels.map { list -> list.filterNot { it.isHidden } }

    val sources: Flow<List<SourceEntity>> = sourceDao.observeAll()

    val history: Flow<List<HistoryEntity>> = historyDao.observeRecent(60)

    fun observeChannel(key: String): Flow<Channel?> = channelDao.observeRow(key).map { it?.toDomain() }

    fun observeStreams(key: String): Flow<List<StreamInfo>> =
        combine(streamDao.observeForChannel(key), healthDao.observeForChannel(key), sourceDao.observeAll()) { streams, health, srcs ->
            buildStreamInfos(streams, health, srcs)
        }

    suspend fun getStreams(key: String): List<StreamInfo> = withContext(Dispatchers.IO) {
        val streams = streamDao.getForChannel(key)
        val health = if (streams.isEmpty()) emptyList() else healthDao.getFor(streams.map { it.url }.distinct())
        buildStreamInfos(streams, health, sourceDao.getAll())
    }

    // ---------------------------------------------------------------- sources & refresh

    suspend fun ensureDefaultSources() = withContext(Dispatchers.IO) {
        if (sourceDao.getAll().isEmpty()) sourceDao.insertIgnore(DefaultSources.entities())
    }

    suspend fun refreshIfStale(maxAgeMs: Long) {
        val enabled = withContext(Dispatchers.IO) { sourceDao.getAll().filter { it.enabled } }
        val newest = enabled.mapNotNull { it.lastSuccessAt }.maxOrNull()
        val empty = withContext(Dispatchers.IO) { channelDao.count() == 0 }
        if (empty || newest == null || now() - newest > maxAgeMs) refresh(force = false)
    }

    fun refreshInBackground(force: Boolean = false) {
        if (_refreshState.value is RefreshState.Running) return
        appScope.launch { refresh(force) }
    }

    suspend fun refresh(force: Boolean = false): RefreshSummary = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val prefs = settings.settings.first()
                val enabled = sourceDao.getAll().filter { it.enabled }
                if (enabled.isEmpty()) {
                    val count = rebuildChannels()
                    return@withContext RefreshSummary(0, 0, 0, count, listOf("No playlist sources are enabled"), now())
                        .also { _lastRefresh.value = it }
                }
                _refreshState.value = RefreshState.Running(0, enabled.size)
                val done = AtomicInteger(0)
                val outcomes = coroutineScope {
                    enabled.map { src ->
                        async {
                            val outcome = refreshSource(src, prefs.indiaOnly, force)
                            _refreshState.value = RefreshState.Running(done.incrementAndGet(), enabled.size)
                            outcome
                        }
                    }.awaitAll()
                }
                val count = rebuildChannels()
                val failures = outcomes.filterIsInstance<SourceOutcome.Failed>()
                val summary = RefreshSummary(
                    updated = outcomes.count { it is SourceOutcome.Updated },
                    notModified = outcomes.count { it is SourceOutcome.NotModified },
                    failed = failures.size,
                    channelCount = count,
                    messages = failures.map { "${it.name}: ${it.message}" },
                    finishedAt = now(),
                )
                _lastRefresh.value = summary
                if (entryFilter == null && prefs.autoHealthCheck && outcomes.any { it is SourceOutcome.Updated }) {
                    startHealthCheck(onlyUnchecked = true)
                }
                summary
            } finally {
                _refreshState.value = RefreshState.Idle
            }
        }
    }

    private sealed interface SourceOutcome {
        data class Updated(val count: Int) : SourceOutcome
        data object NotModified : SourceOutcome
        data class Failed(val name: String, val message: String) : SourceOutcome
    }

    private suspend fun refreshSource(src: SourceEntity, indiaOnly: Boolean, force: Boolean): SourceOutcome {
        val scope = SourceScope.from(src.scope)
        val hasCache = streamDao.countForSource(src.id) > 0
        val useValidators = hasCache && !force
        val result = fetcher.fetch(
            url = src.url,
            etag = if (useValidators) src.etag else null,
            lastModified = if (useValidators) src.lastModified else null,
        ) { entry -> entryFilter?.let { f -> !MetadataExtractor.isYouTube(entry.url) && f(entry) } ?: RegionFilter.accept(entry, scope, indiaOnly) }
        val t = now()
        return when (result) {
            is FetchResult.NotModified -> {
                sourceDao.upsert(src.copy(lastFetchAt = t, lastSuccessAt = t, lastStatus = STATUS_NOT_MODIFIED, lastMessage = "Up to date"))
                SourceOutcome.NotModified
            }
            is FetchResult.Success -> {
                val streams = result.entries
                    .mapIndexed { i, e -> toStreamEntity(src.id, scope, e, i) }
                    .distinctBy { it.id }
                db.withTransaction {
                    streamDao.deleteBySource(src.id)
                    streams.chunked(400).forEach { streamDao.insertAll(it) }
                    sourceDao.upsert(
                        src.copy(
                            etag = result.etag,
                            lastModified = result.lastModified,
                            lastFetchAt = t,
                            lastSuccessAt = t,
                            lastStatus = STATUS_OK,
                            lastMessage = "${streams.size} accepted of ${result.totalEntries} entries",
                            totalEntries = result.totalEntries,
                            acceptedEntries = streams.size,
                            malformedEntries = result.malformed,
                            epgUrl = result.epgUrl,
                        )
                    )
                }
                SourceOutcome.Updated(streams.size)
            }
            is FetchResult.Failure -> {
                // Keep the previously cached streams of this source — they still work offline.
                sourceDao.upsert(src.copy(lastFetchAt = t, lastStatus = STATUS_ERROR, lastMessage = result.message))
                SourceOutcome.Failed(src.name, result.message)
            }
        }
    }

    private fun toStreamEntity(sourceId: String, scope: SourceScope, e: M3uEntry, position: Int): StreamEntity {
        val clean = MetadataExtractor.cleanName(e.name)
        return StreamEntity(
            id = "$sourceId|${e.url.trim()}",
            sourceId = sourceId,
            url = e.url.trim(),
            channelKey = "",
            rawName = e.name,
            name = clean.name,
            tvgId = e.tvgId,
            tvgName = e.tvgName,
            logo = e.tvgLogo,
            groupTitle = e.groupTitle,
            countries = Csv.join(MetadataExtractor.countries(e, scope)),
            categories = Csv.join(MetadataExtractor.categories(e)),
            quality = clean.quality,
            referrer = e.referrer,
            userAgent = e.userAgent,
            geoBlocked = clean.geoBlocked,
            notAlwaysOn = clean.notAlwaysOn,
            position = position,
        )
    }

    /** Merges the cached streams of all enabled sources into de-duplicated channels. */
    private suspend fun rebuildChannels(): Int {
        val streams = streamDao.getActive()
        val order = sourceDao.getAll().associate { it.id to it.sortIndex }
        val inputs = streams.map {
            MergeInput(
                id = it.id,
                sourceId = it.sourceId,
                sourceOrder = order[it.sourceId] ?: 999,
                url = it.url,
                name = it.rawName,
                tvgId = it.tvgId,
                tvgName = it.tvgName,
                logo = it.logo,
                categories = Csv.split(it.categories).toSet(),
                countries = Csv.split(it.countries).toSet(),
            )
        }
        val merged = ChannelMerger.merge(inputs)
        val health = healthDao.getAll().associateBy { it.url }

        val keyByStream = HashMap<String, String>(streams.size)
        merged.forEach { m -> m.streamIds.forEach { keyByStream[it] = m.key } }
        val changedStreams = streams.mapNotNull { s ->
            val k = keyByStream[s.id] ?: return@mapNotNull null
            if (s.channelKey == k) null else s.copy(channelKey = k)
        }

        val channels = merged.map { m ->
            val (status, checkedAt) = aggregate(m.distinctUrls.mapNotNull { health[it] }, m.distinctUrls.size)
            ChannelEntity(
                channelKey = m.key,
                name = m.name,
                logo = m.logo,
                tvgId = m.tvgId,
                categories = Csv.join(m.categories),
                countries = Csv.join(m.countries),
                sourceIds = Csv.join(m.sourceIds),
                sourceCount = m.sourceIds.size,
                streamCount = m.distinctUrls.size,
                status = status.name,
                lastCheckedAt = checkedAt,
                searchText = buildString {
                    m.names.forEach { append(it).append(' ') }
                    m.countries.forEach { append(Countries.name(it)).append(' ') }
                    m.categories.forEach { append(it).append(' ') }
                }.lowercase(Locale.ROOT),
            )
        }

        db.withTransaction {
            changedStreams.chunked(400).forEach { streamDao.updateAll(it) }
            val existing = channelDao.allKeys().toHashSet()
            val fresh = channels.mapTo(HashSet()) { it.channelKey }
            (existing - fresh).toList().chunked(400).forEach { channelDao.deleteKeys(it) }
            channels.chunked(400).forEach { channelDao.upsertAll(it) }
        }
        return channels.size
    }

    private fun aggregate(health: List<StreamHealthEntity>, urlCount: Int): Pair<StreamStatus, Long?> {
        val checkedAt = health.maxOfOrNull { it.checkedAt }
        val statuses = health.map { StreamStatus.from(it.status) }
        val status = when {
            statuses.any { it == StreamStatus.WORKING } -> StreamStatus.WORKING
            urlCount > 0 && health.size >= urlCount && statuses.all { it == StreamStatus.BROKEN } -> StreamStatus.BROKEN
            else -> StreamStatus.UNKNOWN
        }
        return status to checkedAt
    }

    // ---------------------------------------------------------------- source management

    suspend fun setSourceEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        val src = sourceDao.get(id) ?: return@withContext
        sourceDao.upsert(src.copy(enabled = enabled))
        refreshMutex.withLock { rebuildChannels() }
        if (enabled && streamDao.countForSource(id) == 0) refreshInBackground()
    }

    suspend fun addSource(name: String, url: String, scope: SourceScope): String? = withContext(Dispatchers.IO) {
        val clean = url.trim()
        if (!(clean.startsWith("http://", true) || clean.startsWith("https://", true))) {
            return@withContext "Enter a full http:// or https:// playlist URL"
        }
        if (sourceDao.getAll().any { it.url.equals(clean, ignoreCase = true) }) {
            return@withContext "This playlist is already in your sources"
        }
        sourceDao.upsert(
            SourceEntity(
                id = "custom-" + UUID.randomUUID().toString().take(8),
                name = name.trim().ifEmpty { "Custom playlist" },
                url = clean,
                description = "Added by you",
                scope = scope.name,
                enabled = true,
                isDefault = false,
                sortIndex = sourceDao.maxSortIndex() + 1,
            )
        )
        refreshInBackground()
        null
    }

    suspend fun updateSource(id: String, name: String, url: String, scope: SourceScope): String? = withContext(Dispatchers.IO) {
        val src = sourceDao.get(id) ?: return@withContext "Source not found"
        val clean = url.trim()
        if (!(clean.startsWith("http://", true) || clean.startsWith("https://", true))) {
            return@withContext "Enter a full http:// or https:// playlist URL"
        }
        val urlChanged = !clean.equals(src.url, ignoreCase = false)
        val scopeChanged = scope.name != src.scope
        sourceDao.upsert(
            src.copy(
                name = name.trim().ifEmpty { src.name },
                url = clean,
                scope = scope.name,
                etag = if (urlChanged || scopeChanged) null else src.etag,
                lastModified = if (urlChanged || scopeChanged) null else src.lastModified,
            )
        )
        if (urlChanged || scopeChanged) {
            streamDao.deleteBySource(id)
            refreshInBackground(force = true)
        }
        null
    }

    suspend fun deleteSource(id: String) = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            db.withTransaction {
                streamDao.deleteBySource(id)
                sourceDao.delete(id)
            }
            rebuildChannels()
        }
    }

    suspend fun restoreDefaultSources() = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            db.withTransaction {
                streamDao.deleteAll()
                sourceDao.deleteAll()
                sourceDao.insertIgnore(DefaultSources.entities())
            }
        }
        refresh(force = true)
    }

    suspend fun onRegionFilterChanged() {
        withContext(Dispatchers.IO) { sourceDao.clearValidators() }
        refresh(force = true)
    }

    suspend fun clearChannelCache() = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            db.withTransaction {
                streamDao.deleteAll()
                channelDao.deleteAll()
                sourceDao.clearValidators()
            }
        }
    }

    suspend fun resetAllData() = withContext(Dispatchers.IO) {
        healthJob?.cancel()
        refreshMutex.withLock {
            db.clearAllTables()
            sourceDao.insertIgnore(DefaultSources.entities())
        }
    }

    // ---------------------------------------------------------------- stream health

    fun startHealthCheck(channelKeys: Collection<String>? = null, onlyUnchecked: Boolean = false) {
        if (healthJob?.isActive == true) return
        healthJob = appScope.launch { runHealthCheck(channelKeys, onlyUnchecked) }
    }

    fun cancelHealthCheck() {
        healthJob?.cancel()
        _healthState.value = HealthCheckState.Idle
    }

    suspend fun runHealthCheck(channelKeys: Collection<String>? = null, onlyUnchecked: Boolean = false) = healthMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val streams = if (channelKeys == null) streamDao.getActive() else channelKeys.flatMap { streamDao.getForChannel(it) }
                var unique = streams.distinctBy { it.url }
                if (onlyUnchecked) {
                    val known = healthDao.getAll().mapTo(HashSet()) { it.url }
                    unique = unique.filter { it.url !in known }
                }
                if (unique.isEmpty()) return@withContext
                _healthState.value = HealthCheckState.Running(0, unique.size)
                var done = 0
                var working = 0
                var broken = 0
                for (chunk in unique.chunked(48)) {
                    val results = checker.checkAll(chunk.map { StreamProbe(it.url, it.referrer, it.userAgent) }, concurrency = 8)
                    val t = now()
                    healthDao.upsertAll(results.map { (url, r) ->
                        StreamHealthEntity(url, r.status.name, t, r.latencyMs, r.message, VIA_CHECK)
                    })
                    working += results.values.count { it.status == StreamStatus.WORKING }
                    broken += results.values.count { it.status == StreamStatus.BROKEN }
                    done += chunk.size
                    recomputeStatusesFor(chunk.map { it.url })
                    _healthState.value = HealthCheckState.Running(done, unique.size)
                }
                if (channelKeys == null) settings.setLastHealthCheck(now())
                _lastHealth.value = HealthSummary(done, working, broken, now())
            } finally {
                _healthState.value = HealthCheckState.Idle
            }
        }
    }

    /**
     * Channel scan for the TV line-up: for every channel, streams are tried in order until one
     * works, so a channel is confirmed with the fewest probes. Channels are checked in parallel.
     */
    suspend fun runLineupScan(channelKeys: List<String>, recheckWorking: Boolean = false): HealthSummary = healthMutex.withLock {
        withContext(Dispatchers.IO) {
            val total = channelKeys.size
            var done = 0
            var working = 0
            var broken = 0
            val lock = Mutex()
            try {
                _healthState.value = HealthCheckState.Running(0, total)
                val known = healthDao.getAll().associateBy { it.url }
                val sem = kotlinx.coroutines.sync.Semaphore(12)
                kotlinx.coroutines.coroutineScope {
                    channelKeys.map { key ->
                        launch {
                            sem.acquire()
                            try {
                                val streams = streamDao.getForChannel(key).distinctBy { it.url }
                                var ok = false
                                val results = ArrayList<StreamHealthEntity>()
                                // A stream that played or passed recently counts without probing again.
                                val fresh = streams.firstOrNull { s ->
                                    val h = known[s.url]
                                    !recheckWorking && h != null && h.status == StreamStatus.WORKING.name && now() - h.checkedAt < FRESH_MS
                                }
                                if (fresh != null) ok = true
                                else for (s in streams) {
                                    val r = checker.check(StreamProbe(s.url, s.referrer, s.userAgent))
                                    results += StreamHealthEntity(s.url, r.status.name, now(), r.latencyMs, r.message, VIA_CHECK)
                                    if (r.status == StreamStatus.WORKING) { ok = true; break }
                                }
                                if (results.isNotEmpty()) {
                                    healthDao.upsertAll(results)
                                    recomputeStatusesFor(results.map { it.url })
                                }
                                lock.withLock {
                                    done++
                                    if (ok) working++ else broken++
                                    _healthState.value = HealthCheckState.Running(done, total)
                                }
                            } finally {
                                sem.release()
                            }
                        }
                    }
                }
                settings.setLastHealthCheck(now())
                HealthSummary(done, working, broken, now()).also { _lastHealth.value = it }
            } finally {
                _healthState.value = HealthCheckState.Idle
            }
        }
    }

    /** Records what actually happened when the player tried a stream — the most reliable signal there is. */
    suspend fun reportPlayback(url: String, success: Boolean, message: String) = withContext(Dispatchers.IO) {
        healthDao.upsertAll(
            listOf(
                StreamHealthEntity(
                    url = url,
                    status = if (success) StreamStatus.WORKING.name else StreamStatus.BROKEN.name,
                    checkedAt = now(),
                    latencyMs = null,
                    message = message,
                    via = VIA_PLAYBACK,
                )
            )
        )
        recomputeStatusesFor(listOf(url))
    }

    private suspend fun recomputeStatusesFor(urls: List<String>) {
        val keys = urls.distinct().chunked(400).flatMap { streamDao.channelKeysForUrls(it) }.distinct()
        if (keys.isEmpty()) return
        db.withTransaction {
            for (key in keys) {
                val channelUrls = streamDao.getForChannel(key).map { it.url }.distinct()
                if (channelUrls.isEmpty()) continue
                val health = channelUrls.chunked(400).flatMap { healthDao.getFor(it) }
                val (status, checkedAt) = aggregate(health, channelUrls.size)
                channelDao.updateStatus(key, status.name, checkedAt)
            }
        }
    }

    // ---------------------------------------------------------------- personalisation

    suspend fun toggleFavorite(key: String) = withContext(Dispatchers.IO) {
        val cur = userDao.get(key) ?: UserStateEntity(channelKey = key)
        val fav = !cur.favorite
        userDao.upsert(cur.copy(favorite = fav, favoriteOrder = if (fav) userDao.maxFavoriteOrder() + 1 else 0))
    }

    suspend fun setHidden(key: String, hidden: Boolean) = withContext(Dispatchers.IO) {
        val cur = userDao.get(key) ?: UserStateEntity(channelKey = key)
        userDao.upsert(cur.copy(hidden = hidden))
    }

    suspend fun unhideAll() = withContext(Dispatchers.IO) { userDao.unhideAll() }

    /** Moves a favourite up (-1) or down (+1) in the user's custom order. */
    suspend fun moveFavorite(key: String, direction: Int) = withContext(Dispatchers.IO) {
        val favs = userDao.favorites().toMutableList()
        val index = favs.indexOfFirst { it.channelKey == key }
        val target = index + direction
        if (index < 0 || target !in favs.indices) return@withContext
        val tmp = favs[index]; favs[index] = favs[target]; favs[target] = tmp
        userDao.upsertAll(favs.mapIndexed { i, s -> s.copy(favoriteOrder = i + 1) })
    }

    suspend fun recordWatchStart(key: String) = withContext(Dispatchers.IO) {
        val cur = historyDao.get(key)
        historyDao.upsert(
            HistoryEntity(
                channelKey = key,
                lastWatchedAt = now(),
                totalWatchMs = cur?.totalWatchMs ?: 0,
                watchCount = (cur?.watchCount ?: 0) + 1,
            )
        )
        settings.setLastWatched(key)
    }

    suspend fun addWatchTime(key: String, ms: Long) = withContext(Dispatchers.IO) {
        val cur = historyDao.get(key) ?: return@withContext
        historyDao.upsert(cur.copy(totalWatchMs = cur.totalWatchMs + ms, lastWatchedAt = now()))
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        historyDao.deleteAll()
        settings.setLastWatched(null)
    }

    // ---------------------------------------------------------------- mapping

    private fun buildStreamInfos(
        streams: List<StreamEntity>,
        health: List<StreamHealthEntity>,
        sources: List<SourceEntity>,
    ): List<StreamInfo> {
        val healthByUrl = health.associateBy { it.url }
        val sourceNames = sources.associate { it.id to it.name }
        val grouped = LinkedHashMap<String, MutableList<StreamEntity>>()
        streams.forEach { grouped.getOrPut(it.url) { ArrayList() } += it }
        val infos = grouped.map { (url, list) ->
            val h = healthByUrl[url]
            StreamInfo(
                url = url,
                sourceIds = list.map { it.sourceId }.distinct(),
                sourceNames = list.map { sourceNames[it.sourceId] ?: it.sourceId }.distinct(),
                quality = list.firstNotNullOfOrNull { it.quality },
                referrer = list.firstNotNullOfOrNull { it.referrer?.takeIf { r -> r.isNotBlank() } },
                userAgent = list.firstNotNullOfOrNull { it.userAgent?.takeIf { u -> u.isNotBlank() } },
                geoBlocked = list.any { it.geoBlocked },
                notAlwaysOn = list.any { it.notAlwaysOn },
                status = StreamStatus.from(h?.status),
                checkedAt = h?.checkedAt,
                latencyMs = h?.latencyMs,
                message = h?.message,
                checkedVia = h?.via,
            )
        }
        // Streams that passed a check go first, failed ones last; source priority is kept otherwise.
        return infos.sortedBy {
            when (it.status) {
                StreamStatus.WORKING -> 0
                StreamStatus.UNKNOWN -> 1
                StreamStatus.BROKEN -> 2
            }
        }
    }

    private fun ChannelRow.toDomain(): Channel = Channel(
        key = channel.channelKey,
        name = channel.name,
        logo = channel.logo,
        tvgId = channel.tvgId,
        categories = Csv.split(channel.categories),
        countries = Csv.split(channel.countries),
        sourceIds = Csv.split(channel.sourceIds),
        sourceCount = channel.sourceCount,
        streamCount = channel.streamCount,
        status = StreamStatus.from(channel.status),
        lastCheckedAt = channel.lastCheckedAt,
        isFavorite = favorite,
        isHidden = hidden,
        favoriteOrder = favoriteOrder,
        searchText = channel.searchText,
    )

    companion object {
        const val FRESH_MS = 6L * 60 * 60 * 1000
        const val STATUS_OK = "OK"
        const val STATUS_NOT_MODIFIED = "NOT_MODIFIED"
        const val STATUS_ERROR = "ERROR"
        const val VIA_CHECK = "check"
        const val VIA_PLAYBACK = "playback"
    }
}
