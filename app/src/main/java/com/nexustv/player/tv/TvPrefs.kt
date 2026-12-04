package com.nexustv.player.tv

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tvDataStore: DataStore<Preferences> by preferencesDataStore(name = "tv_prefs")

enum class UiStyle(val label: String) {
    LIQUID_GLASS("Liquid Glass"),
    GLASS("Glassmorphism"),
    AURORA("Aurora"),
    NEUMORPHIC("Neumorphism"),
    CLAY("Claymorphism"),
    SKEUO("Skeuomorphic"),
}

enum class AspectFit(val label: String) { FIT("Original"), FILL("Full screen"), ZOOM("Zoom") }

data class TvSettings(
    val favourites: Set<String> = emptySet(),
    val locked: Set<String> = emptySet(),
    val pin: String = "0000",
    /** channelId → chosen language. */
    val languageByChannel: Map<String, String> = emptyMap(),
    val defaultLanguage: String = "Hindi",
    val lastChannel: String? = null,
    val previousChannel: String? = null,
    val scanDoneAt: Long = 0L,
    val bannerSeconds: Int = 5,
    val reducedMotion: Boolean = false,
    val style: UiStyle = UiStyle.LIQUID_GLASS,
    val aspect: AspectFit = AspectFit.FIT,
    val softwareDecoder: Boolean = false,
    /** "channelId|startMillis|title" entries. */
    val reminders: Set<String> = emptySet(),
    val clock24h: Boolean = false,
)

class TvPrefs(private val context: Context) {

    private object K {
        val FAV = stringSetPreferencesKey("fav")
        val LOCKED = stringSetPreferencesKey("locked")
        val PIN = stringPreferencesKey("pin")
        val LANG = stringSetPreferencesKey("lang_by_channel")
        val DEFAULT_LANG = stringPreferencesKey("default_lang")
        val LAST = stringPreferencesKey("last_channel")
        val PREV = stringPreferencesKey("prev_channel")
        val SCAN = longPreferencesKey("scan_done_at")
        val BANNER = intPreferencesKey("banner_seconds")
        val REDUCED = booleanPreferencesKey("reduced_motion")
        val STYLE = stringPreferencesKey("ui_style")
        val ASPECT = stringPreferencesKey("aspect")
        val SW = booleanPreferencesKey("sw_decoder")
        val REMINDERS = stringSetPreferencesKey("reminders")
        val CLOCK = booleanPreferencesKey("clock24")
    }

    val settings: Flow<TvSettings> = context.tvDataStore.data.map { p ->
        TvSettings(
            favourites = p[K.FAV] ?: emptySet(),
            locked = p[K.LOCKED] ?: emptySet(),
            pin = p[K.PIN] ?: "0000",
            languageByChannel = (p[K.LANG] ?: emptySet()).mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
            }.toMap(),
            defaultLanguage = p[K.DEFAULT_LANG] ?: "Hindi",
            lastChannel = p[K.LAST],
            previousChannel = p[K.PREV],
            scanDoneAt = p[K.SCAN] ?: 0L,
            bannerSeconds = p[K.BANNER] ?: 5,
            reducedMotion = p[K.REDUCED] ?: false,
            style = UiStyle.entries.firstOrNull { it.name == p[K.STYLE] } ?: UiStyle.LIQUID_GLASS,
            aspect = AspectFit.entries.firstOrNull { it.name == p[K.ASPECT] } ?: AspectFit.FIT,
            softwareDecoder = p[K.SW] ?: false,
            reminders = p[K.REMINDERS] ?: emptySet(),
            clock24h = p[K.CLOCK] ?: false,
        )
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.tvDataStore.edit { block(it) }
    }

    suspend fun toggleFavourite(id: String) = edit { p ->
        val s = p[K.FAV] ?: emptySet()
        p[K.FAV] = if (id in s) s - id else s + id
    }

    suspend fun toggleLock(id: String) = edit { p ->
        val s = p[K.LOCKED] ?: emptySet()
        p[K.LOCKED] = if (id in s) s - id else s + id
    }

    suspend fun setPin(pin: String) = edit { it[K.PIN] = pin }

    suspend fun setLanguage(channelId: String, language: String) = edit { p ->
        val s = (p[K.LANG] ?: emptySet()).filterNot { it.startsWith("$channelId=") }.toSet()
        p[K.LANG] = s + "$channelId=$language"
    }

    suspend fun setDefaultLanguage(language: String) = edit { p ->
        p[K.DEFAULT_LANG] = language
        p[K.LANG] = emptySet()
    }

    suspend fun setCurrent(id: String) = edit { p ->
        val last = p[K.LAST]
        if (last != null && last != id) p[K.PREV] = last
        p[K.LAST] = id
    }

    suspend fun setScanDone(at: Long) = edit { it[K.SCAN] = at }
    suspend fun setBannerSeconds(v: Int) = edit { it[K.BANNER] = v }
    suspend fun setReducedMotion(v: Boolean) = edit { it[K.REDUCED] = v }
    suspend fun setStyle(v: UiStyle) = edit { it[K.STYLE] = v.name }
    suspend fun setAspect(v: AspectFit) = edit { it[K.ASPECT] = v.name }
    suspend fun setSoftwareDecoder(v: Boolean) = edit { it[K.SW] = v }
    suspend fun setClock24(v: Boolean) = edit { it[K.CLOCK] = v }

    suspend fun toggleReminder(entry: String) = edit { p ->
        val s = p[K.REMINDERS] ?: emptySet()
        p[K.REMINDERS] = if (entry in s) s - entry else s + entry
    }

    suspend fun removeReminders(entries: Collection<String>) = edit { p ->
        p[K.REMINDERS] = (p[K.REMINDERS] ?: emptySet()) - entries.toSet()
    }

    suspend fun clearFavourites() = edit { it[K.FAV] = emptySet() }
}
