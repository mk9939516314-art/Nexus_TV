package com.nexustv.player.tv

import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.lineup.TvChannel

enum class Screen { BOOT, SCAN, LIVE }

enum class Panel { NONE, LIST, GUIDE, MENU, SEARCH, SETTINGS, SIGNAL, OPTIONS, EXIT, PIN, STANDBY }

enum class ScanStage { DOWNLOADING, SCANNING, BUILDING, DONE, FAILED }

data class ScanState(
    val stage: ScanStage = ScanStage.DOWNLOADING,
    val done: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val startedAt: Long = 0,
)

data class ListTab(val label: String, val channels: List<TvChannel>)

enum class PinPurpose { UNLOCK, TOGGLE_LOCK, CHANGE_OLD, CHANGE_NEW }

data class PinState(
    val purpose: PinPurpose = PinPurpose.UNLOCK,
    val entered: String = "",
    val error: Boolean = false,
    val channelId: String? = null,
    val language: String? = null,
)

data class SearchState(
    val query: String = "",
    val keyIndex: Int = 0,
    val inResults: Boolean = false,
    val resultIndex: Int = 0,
    val results: List<TvChannel> = emptyList(),
)

data class GuideState(
    val tab: Int = 0,
    val row: Int = 0,
    /** Focused time: the programme airing at this instant on the focused row is highlighted. */
    val focusTime: Long = 0,
    val windowStart: Long = 0,
)

data class OptionItem(val kind: Kind, val label: String, val value: String = "", val selected: Boolean = false, val payload: Any? = null) {
    enum class Kind { LANGUAGE, AUDIO, FAVOURITE, LOCK, SIGNAL, RETUNE }
}

data class Reminder(val channelId: String, val start: Long, val title: String) {
    val key: String get() = "$channelId|$start|$title"

    companion object {
        fun parse(s: String): Reminder? {
            val p = s.split('|', limit = 3)
            if (p.size < 3) return null
            return Reminder(p[0], p[1].toLongOrNull() ?: return null, p[2])
        }
    }
}

data class TvUiState(
    val screen: Screen = Screen.BOOT,
    val panel: Panel = Panel.NONE,
    val channels: List<TvChannel> = emptyList(),
    val settings: TvSettings = TvSettings(),
    val current: TvChannel? = null,
    val language: String? = null,
    /** Channel shown in the banner (may differ from [current] while zapping). */
    val bannerChannel: TvChannel? = null,
    val bannerVisible: Boolean = false,
    val bannerFull: Boolean = false,
    val digits: String = "",
    val tabs: List<ListTab> = emptyList(),
    val listTab: Int = 0,
    val listIndex: Int = 0,
    val menuIndex: Int = 0,
    val settingsIndex: Int = 0,
    val optionsIndex: Int = 0,
    val options: List<OptionItem> = emptyList(),
    val exitIndex: Int = 0,
    val signalIndex: Int = 0,
    val search: SearchState = SearchState(),
    val guide: GuideState = GuideState(),
    val pin: PinState = PinState(),
    val pinReturn: Panel = Panel.NONE,
    val scan: ScanState = ScanState(),
    val toast: String? = null,
    val toastId: Int = 0,
    val reminderPopup: Reminder? = null,
    val sleepAt: Long? = null,
    val sleepMinutes: Int = 0,
    val unlocked: Set<String> = emptySet(),
    val epg: Map<String, List<ProgrammeEntity>> = emptyMap(),
    val volumeHint: Int = 0,
) {
    val favourites: Set<String> get() = settings.favourites

    fun programmesFor(ch: TvChannel?): List<ProgrammeEntity> {
        ch ?: return emptyList()
        for (k in ch.allKeys) epg[k]?.let { if (it.isNotEmpty()) return it }
        return emptyList()
    }

    fun nowNext(ch: TvChannel?, now: Long): Pair<ProgrammeEntity?, ProgrammeEntity?> {
        val list = programmesFor(ch)
        val i = list.indexOfFirst { it.start <= now && it.stop > now }
        return if (i < 0) null to list.firstOrNull { it.start > now } else list[i] to list.getOrNull(i + 1)
    }

    val guideChannels: List<TvChannel> get() = tabs.getOrNull(guide.tab)?.channels ?: channels
}
