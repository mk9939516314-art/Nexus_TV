package com.nexustv.player.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexustv.player.domain.model.AspectMode
import com.nexustv.player.domain.model.SortMode
import com.nexustv.player.domain.model.StartupScreen
import com.nexustv.player.domain.model.ThemeMode
import com.nexustv.player.domain.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.nexusDataStore: DataStore<Preferences> by preferencesDataStore(name = "nexus_settings")

const val DEFAULT_EPG_URL = "https://epgshare01.online/epgshare01/epg_ripper_IN1.xml.gz"

data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val startup: StartupScreen = StartupScreen.HOME,
    val aspect: AspectMode = AspectMode.FIT,
    val autoPlay: Boolean = true,
    val autoFullscreen: Boolean = false,
    val preferSoftwareDecoding: Boolean = false,
    val subtitlesEnabled: Boolean = false,
    val subtitleLanguage: String = "en",
    val keepScreenOn: Boolean = true,
    val autoRefreshHours: Int = 12,
    val autoHealthCheck: Boolean = true,
    val indiaOnly: Boolean = true,
    val epgUrl: String = DEFAULT_EPG_URL,
    val lastWatchedKey: String? = null,
    val viewMode: ViewMode = ViewMode.GRID,
    val sortMode: SortMode = SortMode.NAME,
    val onlyWorking: Boolean = false,
    val lastHealthCheckAt: Long? = null,
    val epgLastLoadedAt: Long? = null,
    val epgLastMessage: String? = null,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val STARTUP = stringPreferencesKey("startup")
        val ASPECT = stringPreferencesKey("aspect")
        val AUTO_PLAY = booleanPreferencesKey("auto_play")
        val AUTO_FULLSCREEN = booleanPreferencesKey("auto_fullscreen")
        val SOFTWARE_DECODING = booleanPreferencesKey("software_decoding")
        val SUBTITLES = booleanPreferencesKey("subtitles")
        val SUBTITLE_LANG = stringPreferencesKey("subtitle_lang")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val AUTO_REFRESH_HOURS = intPreferencesKey("auto_refresh_hours")
        val AUTO_HEALTH = booleanPreferencesKey("auto_health")
        val INDIA_ONLY = booleanPreferencesKey("india_only")
        val EPG_URL = stringPreferencesKey("epg_url")
        val LAST_WATCHED = stringPreferencesKey("last_watched")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_MODE = stringPreferencesKey("sort_mode")
        val ONLY_WORKING = booleanPreferencesKey("only_working")
        val LAST_HEALTH = longPreferencesKey("last_health")
        val EPG_LOADED = longPreferencesKey("epg_loaded")
        val EPG_MESSAGE = stringPreferencesKey("epg_message")
    }

    private inline fun <reified T : Enum<T>> parse(value: String?, default: T): T =
        value?.let { v -> runCatching { enumValueOf<T>(v) }.getOrNull() } ?: default

    val settings: Flow<AppSettings> = context.nexusDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val d = AppSettings()
            AppSettings(
                theme = parse(p[Keys.THEME], d.theme),
                startup = parse(p[Keys.STARTUP], d.startup),
                aspect = parse(p[Keys.ASPECT], d.aspect),
                autoPlay = p[Keys.AUTO_PLAY] ?: d.autoPlay,
                autoFullscreen = p[Keys.AUTO_FULLSCREEN] ?: d.autoFullscreen,
                preferSoftwareDecoding = p[Keys.SOFTWARE_DECODING] ?: d.preferSoftwareDecoding,
                subtitlesEnabled = p[Keys.SUBTITLES] ?: d.subtitlesEnabled,
                subtitleLanguage = p[Keys.SUBTITLE_LANG] ?: d.subtitleLanguage,
                keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: d.keepScreenOn,
                autoRefreshHours = p[Keys.AUTO_REFRESH_HOURS] ?: d.autoRefreshHours,
                autoHealthCheck = p[Keys.AUTO_HEALTH] ?: d.autoHealthCheck,
                indiaOnly = p[Keys.INDIA_ONLY] ?: d.indiaOnly,
                epgUrl = p[Keys.EPG_URL] ?: d.epgUrl,
                lastWatchedKey = p[Keys.LAST_WATCHED],
                viewMode = parse(p[Keys.VIEW_MODE], d.viewMode),
                sortMode = parse(p[Keys.SORT_MODE], d.sortMode),
                onlyWorking = p[Keys.ONLY_WORKING] ?: d.onlyWorking,
                lastHealthCheckAt = p[Keys.LAST_HEALTH],
                epgLastLoadedAt = p[Keys.EPG_LOADED],
                epgLastMessage = p[Keys.EPG_MESSAGE],
            )
        }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T?) {
        context.nexusDataStore.edit { prefs -> if (value == null) prefs.remove(key) else prefs[key] = value }
    }

    suspend fun setTheme(v: ThemeMode) = put(Keys.THEME, v.name)
    suspend fun setStartup(v: StartupScreen) = put(Keys.STARTUP, v.name)
    suspend fun setAspect(v: AspectMode) = put(Keys.ASPECT, v.name)
    suspend fun setAutoPlay(v: Boolean) = put(Keys.AUTO_PLAY, v)
    suspend fun setAutoFullscreen(v: Boolean) = put(Keys.AUTO_FULLSCREEN, v)
    suspend fun setPreferSoftwareDecoding(v: Boolean) = put(Keys.SOFTWARE_DECODING, v)
    suspend fun setSubtitlesEnabled(v: Boolean) = put(Keys.SUBTITLES, v)
    suspend fun setSubtitleLanguage(v: String) = put(Keys.SUBTITLE_LANG, v)
    suspend fun setKeepScreenOn(v: Boolean) = put(Keys.KEEP_SCREEN_ON, v)
    suspend fun setAutoRefreshHours(v: Int) = put(Keys.AUTO_REFRESH_HOURS, v)
    suspend fun setAutoHealthCheck(v: Boolean) = put(Keys.AUTO_HEALTH, v)
    suspend fun setIndiaOnly(v: Boolean) = put(Keys.INDIA_ONLY, v)
    suspend fun setEpgUrl(v: String) = put(Keys.EPG_URL, v)
    suspend fun setLastWatched(v: String?) = put(Keys.LAST_WATCHED, v)
    suspend fun setViewMode(v: ViewMode) = put(Keys.VIEW_MODE, v.name)
    suspend fun setSortMode(v: SortMode) = put(Keys.SORT_MODE, v.name)
    suspend fun setOnlyWorking(v: Boolean) = put(Keys.ONLY_WORKING, v)
    suspend fun setLastHealthCheck(v: Long) = put(Keys.LAST_HEALTH, v)
    suspend fun setEpgStatus(loadedAt: Long?, message: String?) {
        context.nexusDataStore.edit { prefs ->
            if (loadedAt == null) prefs.remove(Keys.EPG_LOADED) else prefs[Keys.EPG_LOADED] = loadedAt
            if (message == null) prefs.remove(Keys.EPG_MESSAGE) else prefs[Keys.EPG_MESSAGE] = message
        }
    }

    suspend fun resetAll() {
        context.nexusDataStore.edit { it.clear() }
    }
}
