package com.nexustv.player

import android.app.Application
import androidx.room.Room
import com.nexustv.player.data.db.NexusDatabase
import com.nexustv.player.data.epg.EpgRepository
import com.nexustv.player.data.network.ConnectivityObserver
import com.nexustv.player.data.network.PlaylistFetcher
import com.nexustv.player.data.network.StreamHealthChecker
import com.nexustv.player.data.parser.M3uParser
import com.nexustv.player.data.repo.ChannelRepository
import com.nexustv.player.data.settings.SettingsRepository
import com.nexustv.player.work.RefreshScheduler
import com.nexustv.player.lineup.LineupCatalog
import com.nexustv.player.tv.TvPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Manual dependency injection: one place that builds and owns the app's singletons. */
class AppContainer(private val app: Application) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(app.cacheDir, "http_cache"), 30L * 1024 * 1024))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val imageHttpClient: OkHttpClient by lazy { okHttp.newBuilder().cache(null).build() }

    val database: NexusDatabase = Room.databaseBuilder(app, NexusDatabase::class.java, "nexus.db")
        .fallbackToDestructiveMigration()
        .build()

    val settings = SettingsRepository(app)
    val connectivity = ConnectivityObserver(app)
    val isOnline: StateFlow<Boolean> = connectivity.isOnline
        .stateIn(appScope, SharingStarted.Eagerly, connectivity.isOnlineNow())

    private val parser = M3uParser()
    private val fetcher = PlaylistFetcher(okHttp, parser)
    private val healthChecker = StreamHealthChecker(okHttp)

    /** Operator channel line-up (numbers, genres, languages), shipped with the app. */
    val lineup: LineupCatalog by lazy {
        val rows = LineupCatalog.parseCsv(app.assets.open("lineup.csv").bufferedReader().use { it.readText() })
        val aliases = runCatching {
            LineupCatalog.parseAliases(app.assets.open("lineup_aliases.json").bufferedReader().use { it.readText() })
        }.getOrDefault(emptyMap())
        LineupCatalog(rows, aliases)
    }

    val channelRepository = ChannelRepository(
        database, fetcher, healthChecker, settings, appScope,
        entryFilter = { entry -> lineup.match(entry.name, entry.tvgId) != null },
    )
    val tvPrefs = TvPrefs(app)
    val epgRepository = EpgRepository(database, okHttp, settings)
    val refreshScheduler = RefreshScheduler(app)

    fun start() {
        appScope.launch {
            channelRepository.ensureDefaultSources()
            val prefs = settings.settings.first()
            runCatching { refreshScheduler.apply(prefs.autoRefreshHours) }
        }
    }

    fun clearTemporaryCaches() {
        runCatching { okHttp.cache?.evictAll() }
        app.cacheDir.listFiles()?.forEach { f ->
            if (f.name != "http_cache") runCatching { f.deleteRecursively() }
        }
    }
}
