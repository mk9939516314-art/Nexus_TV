package com.nexustv.player.domain.model

import java.util.Locale

enum class StreamStatus { UNKNOWN, WORKING, BROKEN;
    companion object {
        fun from(value: String?): StreamStatus = entries.firstOrNull { it.name == value } ?: UNKNOWN
    }
}

/** A single playable URL for a channel, de-duplicated across sources. */
data class StreamInfo(
    val url: String,
    val sourceIds: List<String>,
    val sourceNames: List<String>,
    val quality: String?,
    val referrer: String?,
    val userAgent: String?,
    val geoBlocked: Boolean,
    val notAlwaysOn: Boolean,
    val status: StreamStatus,
    val checkedAt: Long?,
    val latencyMs: Long?,
    val message: String?,
    val checkedVia: String?,
)

data class Channel(
    val key: String,
    val name: String,
    val logo: String?,
    val tvgId: String?,
    val categories: List<String>,
    val countries: List<String>,
    val sourceIds: List<String>,
    val sourceCount: Int,
    val streamCount: Int,
    val status: StreamStatus,
    val lastCheckedAt: Long?,
    val isFavorite: Boolean,
    val isHidden: Boolean,
    val favoriteOrder: Int,
    val searchText: String,
)

data class GroupCount(val name: String, val count: Int)

enum class ThemeMode(val label: String) { DARK("Nexus Dark"), AMOLED("AMOLED Black"), MIDNIGHT("Midnight Blue") }

enum class StartupScreen(val label: String) {
    HOME("Home dashboard"), CHANNELS("All channels"), LAST_CHANNEL("Last watched channel")
}

enum class AspectMode(val label: String) {
    FIT("Fit"), FILL("Stretch"), ZOOM("Zoom / crop"), RATIO_16_9("16:9"), RATIO_4_3("4:3");

    fun next(): AspectMode = entries[(ordinal + 1) % entries.size]
}

enum class SortMode(val label: String) { NAME("Name (A–Z)"), COUNTRY("Country"), CATEGORY("Category") }

enum class ViewMode { GRID, LIST }

object Countries {
    fun name(code: String): String {
        val c = code.uppercase(Locale.ROOT)
        if (c == "IN") return "India"
        if (c == "UK") return "United Kingdom"
        @Suppress("DEPRECATION")
        val display = Locale("", c).getDisplayCountry(Locale.ENGLISH)
        return display.ifBlank { c }
    }
}
