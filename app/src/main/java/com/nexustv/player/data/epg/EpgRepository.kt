package com.nexustv.player.data.epg

import androidx.room.withTransaction
import com.nexustv.player.data.db.NexusDatabase
import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.data.network.NetworkErrors
import com.nexustv.player.data.network.await
import com.nexustv.player.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

data class EpgState(val loading: Boolean = false, val error: String? = null)

/**
 * Loads a real XMLTV guide and keeps only programmes for channels in the local database.
 * If no guide is available, the UI says so — schedules are never invented.
 */
class EpgRepository(
    private val db: NexusDatabase,
    baseClient: OkHttpClient,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val client = baseClient.newBuilder().readTimeout(60, TimeUnit.SECONDS).callTimeout(5, TimeUnit.MINUTES).build()
    private val programmeDao = db.programmeDao()
    private val mutex = Mutex()

    private val _state = MutableStateFlow(EpgState())
    val state: StateFlow<EpgState> = _state.asStateFlow()

    fun observeWindow(from: Long, to: Long): Flow<List<ProgrammeEntity>> = programmeDao.observeWindow(from, to)

    fun observeNowNext(key: String): Flow<List<ProgrammeEntity>> = programmeDao.observeNowNext(key, now())

    suspend fun loadIfStale(maxAgeMs: Long = TimeUnit.HOURS.toMillis(12)) {
        val last = settings.settings.first().epgLastLoadedAt
        if (last == null || now() - last > maxAgeMs) load()
    }

    suspend fun load(): Result<Int> = mutex.withLock {
        withContext(Dispatchers.IO) {
            _state.value = EpgState(loading = true)
            try {
                val url = settings.settings.first().epgUrl.trim()
                if (url.isEmpty()) throw IllegalStateException("No guide (EPG) URL is set")
                val matcher = EpgChannelMatcher(db.channelDao().getAll(), db.streamDao().getActive())
                val t = now()
                val windowStart = t - TimeUnit.HOURS.toMillis(3)
                val windowEnd = t + TimeUnit.HOURS.toMillis(30)
                val job = coroutineContext[Job]

                val request = Request.Builder().url(url).header("User-Agent", "NexusTV/1.0 (Android)").build()
                val output = client.newCall(request).await().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("Guide server: " + NetworkErrors.describeHttp(response.code))
                    val body = response.body ?: throw IllegalStateException("Guide server sent an empty response")
                    openMaybeGzip(body.byteStream()).use { input ->
                        XmltvParser(matcher, windowStart, windowEnd).parse(input) { job?.isActive == false }
                    }
                }

                db.withTransaction {
                    programmeDao.deleteAll()
                    output.programmes.chunked(500).forEach { programmeDao.insertAll(it) }
                }
                val message = if (output.matchedChannels == 0) {
                    "Guide loaded (${output.totalChannels} channels) but none matched your channel list"
                } else {
                    "Guide matched ${output.matchedChannels} of your channels"
                }
                settings.setEpgStatus(now(), message)
                _state.value = EpgState(loading = false)
                Result.success(output.matchedChannels)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    _state.value = EpgState(loading = false)
                    throw e
                }
                val msg = when (e) {
                    is IllegalStateException -> e.message ?: "Guide could not be loaded"
                    else -> "Guide could not be loaded: " + NetworkErrors.describe(e)
                }
                _state.value = EpgState(loading = false, error = msg)
                Result.failure(e)
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        programmeDao.deleteAll()
        settings.setEpgStatus(null, null)
    }

    private fun openMaybeGzip(raw: InputStream): InputStream {
        val buffered = BufferedInputStream(raw, 64 * 1024)
        buffered.mark(4)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        return if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(buffered, 64 * 1024) else buffered
    }
}
