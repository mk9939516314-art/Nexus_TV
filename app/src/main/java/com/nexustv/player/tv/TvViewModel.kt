package com.nexustv.player.tv

import android.app.Application
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexustv.player.NexusApp
import com.nexustv.player.data.repo.HealthCheckState
import com.nexustv.player.data.repo.RefreshState
import com.nexustv.player.lineup.LineupKeys
import com.nexustv.player.lineup.TvChannel
import com.nexustv.player.lineup.TvGenre
import com.nexustv.player.lineup.TvLineupBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

sealed interface TvEvent { data object Finish : TvEvent }

object Keyboard {
    const val SPACE = "␣"
    const val DEL = "⌫"
    const val CLEAR = "CLR"
    const val COLUMNS = 7
    val KEYS: List<String> = ('A'..'Z').map { it.toString() } + ('0'..'9').map { it.toString() } + listOf(SPACE, DEL, CLEAR)
}

object MenuItems {
    val ITEMS = listOf(
        "Live TV" to "live", "TV Guide" to "guide", "All Channels" to "list",
        "Favourites" to "fav", "Search" to "search", "Audio Language" to "lang",
        "Signal Info" to "signal", "Settings" to "settings", "Channel Scan" to "scan",
    )
    const val COLUMNS = 3
}

object SettingRows {
    val LANGUAGES = listOf("Hindi", "English", "Tamil", "Telugu", "Kannada", "Malayalam", "Bengali", "Marathi")
    val BANNER = listOf(3, 5, 8, 10)
    val SLEEP = listOf(0, 15, 30, 60, 90, 120)
    val ROWS = listOf(
        "Display Style", "Default Audio Language", "Info Banner Duration", "Picture Format", "Clock Format",
        "Animations", "Video Decoder", "Sleep Timer", "Change Parental PIN", "Clear Favourites", "Channel Scan", "About",
    )
}

@OptIn(FlowPreview::class)
class TvViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as NexusApp).container
    private val repo = container.channelRepository
    private val prefs = container.tvPrefs
    private val catalog by lazy { container.lineup }

    val tuner = TvPlayer(app, viewModelScope, repo, container.isOnline)

    private val _ui = MutableStateFlow(TvUiState())
    val ui: StateFlow<TvUiState> = _ui.asStateFlow()

    private val _events = MutableSharedFlow<TvEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<TvEvent> = _events

    private var bannerJob: Job? = null
    private var digitJob: Job? = null
    private var zapJob: Job? = null
    private var toastJob: Job? = null
    private var scanJob: Job? = null
    private var lineupReady = false
    private val bootAt = System.currentTimeMillis()

    init {
        viewModelScope.launch {
            prefs.settings.collect { s ->
                val old = _ui.value.settings
                _ui.update { it.copy(settings = s) }
                if (old.favourites != s.favourites) rebuildTabs()
                if (old.softwareDecoder != s.softwareDecoder && tuner.player.value != null) {
                    tuner.attach(container.settings.settings.first(), s.softwareDecoder)
                    _ui.value.current?.let { tune(it, _ui.value.language, showBanner = false) }
                }
            }
        }
        viewModelScope.launch {
            repo.allChannels
                .conflate()
                .debounce(400)
                .map { TvLineupBuilder.build(catalog, it) }
                .flowOn(Dispatchers.Default)
                .collect { list ->
                    _ui.update { st ->
                        st.copy(
                            channels = list,
                            current = st.current?.let { c -> list.firstOrNull { it.id == c.id } ?: c },
                            scan = if (st.screen == Screen.SCAN) st.scan.copy(found = list.size) else st.scan,
                        )
                    }
                    rebuildTabs()
                    lineupReady = true
                }
        }
        viewModelScope.launch {
            val from = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(4)
            container.epgRepository.observeWindow(from, from + TimeUnit.HOURS.toMillis(30))
                .map { list -> list.groupBy { it.channelKey }.mapValues { e -> e.value.sortedBy { it.start } } }
                .flowOn(Dispatchers.Default)
                .collect { m -> _ui.update { it.copy(epg = m) } }
        }
        viewModelScope.launch { runCatching { container.epgRepository.loadIfStale() } }
        viewModelScope.launch { boot() }
        viewModelScope.launch { tickers() }
        viewModelScope.launch {
            container.isOnline.collect { online ->
                if (!online && _ui.value.screen == Screen.LIVE) toast("No network connection")
            }
        }
    }

    // ---------------------------------------------------------------- boot & scan

    private suspend fun boot() {
        tuner.attach(container.settings.settings.first(), prefs.settings.first().softwareDecoder)
        val s = prefs.settings.first()
        // Wait for the first line-up build (or a short timeout) while the boot animation plays.
        val waitUntil = System.currentTimeMillis() + 4_000
        while (!lineupReady && System.currentTimeMillis() < waitUntil) delay(100)
        val elapsed = System.currentTimeMillis() - bootAt
        if (elapsed < BOOT_MS) delay(BOOT_MS - elapsed)
        val channels = _ui.value.channels
        if (s.scanDoneAt == 0L || channels.isEmpty()) {
            startScan()
        } else {
            enterLive()
            if (System.currentTimeMillis() - s.scanDoneAt > TimeUnit.HOURS.toMillis(12)) backgroundRescan()
        }
    }

    private fun enterLive() {
        val st = _ui.value
        val s = st.settings
        val ch = st.channels.firstOrNull { it.id == s.lastChannel } ?: st.channels.firstOrNull()
        _ui.update { it.copy(screen = Screen.LIVE, panel = Panel.NONE) }
        if (ch != null) tune(ch, null) else toast("No channels. Open Menu → Channel Scan")
    }

    fun startScan() {
        scanJob?.cancel()
        tuner.stop()
        _ui.update { it.copy(screen = Screen.SCAN, panel = Panel.NONE, scan = ScanState(startedAt = System.currentTimeMillis(), found = it.channels.size)) }
        scanJob = viewModelScope.launch {
            val progress = launch {
                launch {
                    repo.refreshState.collect { r ->
                        if (r is RefreshState.Running) _ui.update { it.copy(scan = it.scan.copy(stage = ScanStage.DOWNLOADING, done = r.done, total = r.total)) }
                    }
                }
                launch {
                    repo.healthState.collect { h ->
                        if (h is HealthCheckState.Running) _ui.update { it.copy(scan = it.scan.copy(stage = ScanStage.SCANNING, done = h.done, total = h.total)) }
                    }
                }
            }
            runCatching { repo.refresh(force = true) }
            _ui.update { it.copy(scan = it.scan.copy(stage = ScanStage.SCANNING, done = 0, total = 0)) }
            val all = repo.allChannels.first()
            val keys = TvLineupBuilder.lineupKeys(catalog, all)
            runCatching { repo.runLineupScan(keys) }
            progress.cancel()
            _ui.update { it.copy(scan = it.scan.copy(stage = ScanStage.BUILDING)) }
            delay(1_200) // let the line-up rebuild from the new results
            val found = TvLineupBuilder.build(catalog, repo.allChannels.first())
            _ui.update { it.copy(channels = found, scan = it.scan.copy(stage = if (found.isEmpty()) ScanStage.FAILED else ScanStage.DONE, found = found.size)) }
            rebuildTabs()
            if (found.isNotEmpty()) {
                prefs.setScanDone(System.currentTimeMillis())
                delay(3_000)
                if (_ui.value.screen == Screen.SCAN) enterLive()
            }
        }
    }

    private fun backgroundRescan() {
        viewModelScope.launch {
            runCatching { repo.refresh(force = false) }
            val keys = TvLineupBuilder.lineupKeys(catalog, repo.allChannels.first())
            runCatching { repo.runLineupScan(keys) }
            prefs.setScanDone(System.currentTimeMillis())
        }
    }

    private fun rebuildTabs() {
        val st = _ui.value
        val chans = st.channels
        val tabs = ArrayList<ListTab>()
        tabs += ListTab("All Channels", chans)
        tabs += ListTab("Favourites", chans.filter { it.id in st.settings.favourites })
        val byGenre = chans.groupBy { it.genre }
        for (g in TvGenre.entries) byGenre[g]?.let { tabs += ListTab(g.label, it) }
        _ui.update { it.copy(tabs = tabs, listTab = it.listTab.coerceIn(0, tabs.size - 1)) }
    }

    private suspend fun tickers() {
        while (true) {
            delay(15_000)
            val st = _ui.value
            val now = System.currentTimeMillis()
            st.sleepAt?.let { at ->
                if (now >= at) {
                    tuner.pause()
                    _ui.update { it.copy(panel = Panel.STANDBY, sleepAt = null, sleepMinutes = 0) }
                }
            }
            val due = st.settings.reminders.mapNotNull { Reminder.parse(it) }
            val fire = due.firstOrNull { it.start in (now - 60_000)..(now + 60_000) }
            val stale = due.filter { it.start < now - 60_000 }.map { it.key }
            if (stale.isNotEmpty()) prefs.removeReminders(stale)
            if (fire != null && st.reminderPopup == null) {
                prefs.removeReminders(listOf(fire.key))
                _ui.update { it.copy(reminderPopup = fire) }
            }
        }
    }

    // ---------------------------------------------------------------- tuning

    fun tune(ch: TvChannel, language: String?, showBanner: Boolean = true) {
        val st = _ui.value
        val lang = language ?: st.settings.languageByChannel[ch.id]
            ?: ch.feeds.firstOrNull { it.language.equals(st.settings.defaultLanguage, true) }?.language
            ?: ch.defaultFeed.language
        if (ch.id in st.settings.locked && ch.id !in st.unlocked) {
            tuner.stop()
            _ui.update { it.copy(current = ch, language = lang, bannerChannel = ch, panel = Panel.PIN, pinReturn = Panel.NONE, pin = PinState(PinPurpose.UNLOCK, channelId = ch.id, language = lang)) }
            return
        }
        _ui.update { it.copy(current = ch, language = lang, bannerChannel = ch) }
        tuner.tune(ch, lang)
        viewModelScope.launch {
            prefs.setCurrent(ch.id)
            ch.feed(lang).channelKeys.firstOrNull()?.let { runCatching { repo.recordWatchStart(it) } }
        }
        if (showBanner) showBanner()
    }

    private fun tuneNumber(n: Int) {
        val chans = _ui.value.channels
        val ch = chans.firstOrNull { c -> c.feeds.any { n in it.numbers } }
        if (ch == null) {
            toast("Channel $n is not available")
            return
        }
        val lang = ch.feeds.first { n in it.numbers }.language
        val language = if (ch.feeds.size > 1) lang else null
        tune(ch, language)
    }

    private fun zap(delta: Int) {
        val st = _ui.value
        val list = st.channels
        if (list.isEmpty()) return
        val base = st.bannerChannel ?: st.current ?: list.first()
        val i = list.indexOfFirst { it.id == base.id }.let { if (it < 0) 0 else it }
        val next = list[(i + delta + list.size) % list.size]
        _ui.update { it.copy(bannerChannel = next, bannerVisible = true, bannerFull = false) }
        zapJob?.cancel()
        zapJob = viewModelScope.launch {
            delay(ZAP_DEBOUNCE_MS)
            tune(next, null)
        }
    }

    private fun recall() {
        val st = _ui.value
        val prev = st.channels.firstOrNull { it.id == st.settings.previousChannel }
        if (prev == null) toast("No previous channel") else tune(prev, null)
    }

    fun showBanner(full: Boolean = false) {
        _ui.update { it.copy(bannerVisible = true, bannerFull = full, bannerChannel = it.current ?: it.bannerChannel) }
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(_ui.value.settings.bannerSeconds * 1000L + if (full) 4000 else 0)
            _ui.update { it.copy(bannerVisible = false, bannerFull = false) }
        }
    }

    private fun hideBanner() {
        bannerJob?.cancel()
        _ui.update { it.copy(bannerVisible = false, bannerFull = false) }
    }

    fun toast(text: String) {
        _ui.update { it.copy(toast = text, toastId = it.toastId + 1) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(2_800)
            _ui.update { it.copy(toast = null) }
        }
    }

    private fun digit(d: Int) {
        val st = _ui.value
        val next = (st.digits + d).takeLast(4)
        _ui.update { it.copy(digits = next) }
        digitJob?.cancel()
        if (next.length == 4) { commitDigits(); return }
        digitJob = viewModelScope.launch {
            delay(DIGIT_TIMEOUT_MS)
            commitDigits()
        }
    }

    private fun commitDigits() {
        digitJob?.cancel()
        val d = _ui.value.digits
        _ui.update { it.copy(digits = "") }
        d.toIntOrNull()?.let { if (it > 0) tuneNumber(it) }
    }

    // ---------------------------------------------------------------- panels

    fun openPanel(p: Panel) {
        val st = _ui.value
        when (p) {
            Panel.LIST -> {
                val tab = st.listTab.coerceIn(0, (st.tabs.size - 1).coerceAtLeast(0))
                val items = st.tabs.getOrNull(tab)?.channels.orEmpty()
                val idx = items.indexOfFirst { it.id == st.current?.id }.coerceAtLeast(0)
                _ui.update { it.copy(panel = p, listTab = tab, listIndex = idx) }
            }
            Panel.GUIDE -> {
                val now = System.currentTimeMillis()
                val start = now - now % HALF_HOUR
                val rows = st.tabs.getOrNull(0)?.channels.orEmpty()
                val row = rows.indexOfFirst { it.id == st.current?.id }.coerceAtLeast(0)
                _ui.update { it.copy(panel = p, guide = GuideState(tab = 0, row = row, focusTime = now, windowStart = start)) }
            }
            Panel.OPTIONS -> {
                _ui.update { it.copy(panel = p, options = buildOptions(), optionsIndex = 0) }
            }
            Panel.SEARCH -> _ui.update { it.copy(panel = p, search = SearchState(results = it.channels.take(40))) }
            Panel.EXIT -> _ui.update { it.copy(panel = p, exitIndex = 0) }
            Panel.SIGNAL -> _ui.update { it.copy(panel = p, signalIndex = (tuner.state.value.transponder - 1).coerceAtLeast(0)) }
            else -> _ui.update { it.copy(panel = p) }
        }
        if (p != Panel.NONE) hideBanner()
    }

    private fun closePanel() {
        _ui.update { it.copy(panel = Panel.NONE) }
    }

    private fun buildOptions(): List<OptionItem> {
        val st = _ui.value
        val ch = st.current ?: return emptyList()
        val out = ArrayList<OptionItem>()
        if (ch.feeds.size > 1) {
            ch.feeds.forEach { f -> out += OptionItem(OptionItem.Kind.LANGUAGE, f.language, "CH ${f.numbers.min()}", f.language == st.language, f.language) }
        } else {
            val audio = tuner.state.value.audioOptions
            if (audio.size > 1) audio.forEach { a -> out += OptionItem(OptionItem.Kind.AUDIO, a.label, "Audio", a.selected, a) }
            else out += OptionItem(OptionItem.Kind.LANGUAGE, ch.defaultFeed.language, "Only language", true, ch.defaultFeed.language)
        }
        out += OptionItem(OptionItem.Kind.FAVOURITE, if (ch.id in st.favourites) "Remove from Favourites" else "Add to Favourites")
        out += OptionItem(OptionItem.Kind.LOCK, if (ch.id in st.settings.locked) "Unlock Channel" else "Lock Channel", "PIN")
        out += OptionItem(OptionItem.Kind.RETUNE, "Retune Channel")
        out += OptionItem(OptionItem.Kind.SIGNAL, "Signal Information")
        return out
    }

    private fun cycleLanguage() {
        val st = _ui.value
        val ch = st.current ?: return
        if (ch.feeds.size > 1) {
            val i = ch.feeds.indexOfFirst { it.language == st.language }
            val next = ch.feeds[(i + 1) % ch.feeds.size].language
            setLanguage(ch, next)
        } else {
            val audio = tuner.state.value.audioOptions
            if (audio.size > 1) {
                val i = audio.indexOfFirst { it.selected }
                val next = audio[(i + 1) % audio.size]
                tuner.selectAudio(next)
                toast("Audio: ${next.label}")
            } else toast("${ch.name} is available in ${ch.defaultFeed.language} only")
        }
    }

    private fun setLanguage(ch: TvChannel, language: String) {
        viewModelScope.launch { prefs.setLanguage(ch.id, language) }
        toast("Language: $language")
        tune(ch, language)
    }

    // ---------------------------------------------------------------- key handling

    /** Returns true when the key was handled. Every remote button goes through here. */
    fun onKey(code: Int, unicode: Int): Boolean {
        val st = _ui.value
        if (st.screen == Screen.BOOT) return code != KeyEvent.KEYCODE_HOME
        if (st.reminderPopup != null) {
            when (code) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    val r = st.reminderPopup
                    _ui.update { it.copy(reminderPopup = null) }
                    st.channels.firstOrNull { it.id == r.channelId }?.let { closePanel(); tune(it, null) }
                }
                else -> _ui.update { it.copy(reminderPopup = null) }
            }
            return true
        }
        if (st.screen == Screen.SCAN) return onScanKey(code)
        if (isBack(code) && st.digits.isNotEmpty() && st.panel == Panel.NONE) {
            digitJob?.cancel(); _ui.update { it.copy(digits = "") }; return true
        }
        return when (st.panel) {
            Panel.NONE -> onLiveKey(code)
            Panel.LIST -> onListKey(code)
            Panel.GUIDE -> onGuideKey(code)
            Panel.MENU -> onMenuKey(code)
            Panel.SEARCH -> onSearchKey(code, unicode)
            Panel.SETTINGS -> onSettingsKey(code)
            Panel.SIGNAL -> onSignalKey(code)
            Panel.OPTIONS -> onOptionsKey(code)
            Panel.EXIT -> onExitKey(code)
            Panel.PIN -> onPinKey(code)
            Panel.STANDBY -> { closePanel(); tuner.resume(); showBanner(); true }
        }
    }

    private fun isBack(code: Int) = code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
    private fun isOk(code: Int) = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A
    private fun digitOf(code: Int): Int? = when (code) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
        else -> null
    }

    /** Shortcut keys that work from (almost) anywhere, like the coloured keys on a DTH remote. */
    private fun globalKey(code: Int): Boolean {
        when (code) {
            KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV_DATA_SERVICE -> { openPanel(Panel.GUIDE); return true }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> { openPanel(Panel.MENU); return true }
            KeyEvent.KEYCODE_SEARCH -> { openPanel(Panel.SEARCH); return true }
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK, KeyEvent.KEYCODE_PROG_GREEN -> { closePanel(); cycleLanguage(); return true }
            KeyEvent.KEYCODE_LAST_CHANNEL -> { closePanel(); recall(); return true }
            KeyEvent.KEYCODE_PROG_BLUE, KeyEvent.KEYCODE_TV_INPUT -> { openPanel(Panel.SIGNAL); return true }
        }
        return false
    }

    private fun onLiveKey(code: Int): Boolean {
        digitOf(code)?.let { digit(it); return true }
        if (globalKey(code)) return true
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> zap(+1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> zap(-1)
            KeyEvent.KEYCODE_DPAD_LEFT -> openPanel(Panel.MENU)
            KeyEvent.KEYCODE_DPAD_RIGHT -> openPanel(Panel.OPTIONS)
            KeyEvent.KEYCODE_INFO -> if (_ui.value.bannerVisible && !_ui.value.bannerFull) showBanner(full = true) else showBanner()
            KeyEvent.KEYCODE_PROG_RED -> { openPanel(Panel.LIST); _ui.update { it.copy(listTab = 1.coerceAtMost(it.tabs.size - 1), listIndex = 0) } }
            KeyEvent.KEYCODE_PROG_YELLOW -> openPanel(Panel.SEARCH)
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY -> { tuner.resume(); showBanner() }
            else -> when {
                isOk(code) -> if (_ui.value.digits.isNotEmpty()) commitDigits() else openPanel(Panel.LIST)
                isBack(code) -> if (_ui.value.bannerVisible) hideBanner() else openPanel(Panel.EXIT)
                else -> return false
            }
        }
        return true
    }

    private fun onScanKey(code: Int): Boolean {
        val st = _ui.value
        when {
            isOk(code) && st.scan.stage == ScanStage.FAILED -> startScan()
            isOk(code) && st.scan.stage == ScanStage.DONE -> enterLive()
            isBack(code) -> if (st.scan.stage == ScanStage.DONE || (st.channels.isNotEmpty() && st.settings.scanDoneAt > 0)) {
                scanJob?.cancel(); enterLive()
            } else {
                _ui.update { it.copy(panel = if (it.panel == Panel.EXIT) Panel.NONE else Panel.EXIT, exitIndex = 0) }
            }
            st.panel == Panel.EXIT -> return onExitKey(code)
        }
        return true
    }

    private fun onListKey(code: Int): Boolean {
        val st = _ui.value
        val items = st.tabs.getOrNull(st.listTab)?.channels.orEmpty()
        digitOf(code)?.let { d ->
            closePanel(); digit(d); return true
        }
        if (globalKey(code)) return true
        when {
            code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(listIndex = if (items.isEmpty()) 0 else (it.listIndex - 1 + items.size) % items.size) }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(listIndex = if (items.isEmpty()) 0 else (it.listIndex + 1) % items.size) }
            code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP -> _ui.update { it.copy(listIndex = (it.listIndex - 8).coerceAtLeast(0)) }
            code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN -> _ui.update { it.copy(listIndex = (it.listIndex + 8).coerceAtMost((items.size - 1).coerceAtLeast(0))) }
            code == KeyEvent.KEYCODE_DPAD_LEFT -> switchTab(-1)
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> switchTab(+1)
            code == KeyEvent.KEYCODE_PROG_RED -> switchTab(+1)
            code == KeyEvent.KEYCODE_PROG_YELLOW -> items.getOrNull(st.listIndex)?.let { viewModelScope.launch { prefs.toggleFavourite(it.id) } }
            isOk(code) -> items.getOrNull(st.listIndex)?.let { closePanel(); tune(it, null) }
            isBack(code) -> closePanel()
            else -> return false
        }
        return true
    }

    private fun switchTab(delta: Int) {
        val st = _ui.value
        if (st.tabs.isEmpty()) return
        val t = (st.listTab + delta + st.tabs.size) % st.tabs.size
        val items = st.tabs[t].channels
        _ui.update { it.copy(listTab = t, listIndex = items.indexOfFirst { c -> c.id == st.current?.id }.coerceAtLeast(0)) }
    }

    private fun onGuideKey(code: Int): Boolean {
        val st = _ui.value
        val g = st.guide
        val rows = st.guideChannels
        if (globalKey(code) && code != KeyEvent.KEYCODE_GUIDE) return true
        when {
            code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(guide = g.copy(row = if (rows.isEmpty()) 0 else (g.row - 1 + rows.size) % rows.size)) }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(guide = g.copy(row = if (rows.isEmpty()) 0 else (g.row + 1) % rows.size)) }
            code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP -> _ui.update { it.copy(guide = g.copy(row = (g.row - 7).coerceAtLeast(0))) }
            code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN -> _ui.update { it.copy(guide = g.copy(row = (g.row + 7).coerceAtMost((rows.size - 1).coerceAtLeast(0)))) }
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> moveGuideTime(rows.getOrNull(g.row), +1)
            code == KeyEvent.KEYCODE_DPAD_LEFT -> moveGuideTime(rows.getOrNull(g.row), -1)
            code == KeyEvent.KEYCODE_PROG_RED -> {
                val t = if (st.tabs.isEmpty()) 0 else (g.tab + 1) % st.tabs.size
                _ui.update { it.copy(guide = g.copy(tab = t, row = 0)) }
            }
            code == KeyEvent.KEYCODE_GUIDE || isBack(code) -> closePanel()
            isOk(code) -> {
                val ch = rows.getOrNull(g.row) ?: return true
                val now = System.currentTimeMillis()
                val prog = st.programmesFor(ch).firstOrNull { it.start <= g.focusTime && it.stop > g.focusTime }
                if (prog == null || prog.start <= now) { closePanel(); tune(ch, null) }
                else {
                    val r = Reminder(ch.id, prog.start, prog.title)
                    val had = r.key in st.settings.reminders
                    viewModelScope.launch { prefs.toggleReminder(r.key) }
                    toast(if (had) "Reminder removed" else "Reminder set for ${prog.title}")
                }
            }
            else -> digitOf(code)?.let { d -> closePanel(); digit(d) } ?: return false
        }
        return true
    }

    private fun moveGuideTime(ch: TvChannel?, dir: Int) {
        val st = _ui.value
        val g = st.guide
        val now = System.currentTimeMillis()
        val progs = st.programmesFor(ch)
        val cur = progs.indexOfFirst { it.start <= g.focusTime && it.stop > g.focusTime }
        var focus = when {
            cur >= 0 && dir > 0 -> progs.getOrNull(cur + 1)?.start ?: (g.focusTime + HALF_HOUR)
            cur >= 0 && dir < 0 -> progs.getOrNull(cur - 1)?.let { maxOf(it.start, now) } ?: (g.focusTime - HALF_HOUR)
            dir > 0 -> progs.firstOrNull { it.start > g.focusTime }?.start ?: (g.focusTime + HALF_HOUR)
            else -> progs.lastOrNull { it.stop <= g.focusTime }?.let { maxOf(it.start, now) } ?: (g.focusTime - HALF_HOUR)
        }
        val minFocus = now
        val maxFocus = now + TimeUnit.HOURS.toMillis(24)
        focus = focus.coerceIn(minFocus, maxFocus)
        var start = g.windowStart
        val span = GUIDE_SPAN
        if (focus >= start + span) start = focus - focus % HALF_HOUR - span + HALF_HOUR * 2
        if (focus < start) start = focus - focus % HALF_HOUR
        val earliest = now - now % HALF_HOUR
        if (start < earliest) start = earliest
        _ui.update { it.copy(guide = g.copy(focusTime = focus + 1, windowStart = start)) }
    }

    private fun onMenuKey(code: Int): Boolean {
        val st = _ui.value
        val n = MenuItems.ITEMS.size
        val c = MenuItems.COLUMNS
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT -> _ui.update { it.copy(menuIndex = if (st.menuIndex % c == 0) st.menuIndex + c - 1 else st.menuIndex - 1) }
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> _ui.update { it.copy(menuIndex = if (st.menuIndex % c == c - 1) st.menuIndex - c + 1 else st.menuIndex + 1) }
            code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(menuIndex = (st.menuIndex - c + n) % n) }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(menuIndex = (st.menuIndex + c) % n) }
            isOk(code) -> when (MenuItems.ITEMS[st.menuIndex].second) {
                "live" -> { closePanel(); showBanner() }
                "guide" -> openPanel(Panel.GUIDE)
                "list" -> { openPanel(Panel.LIST); _ui.update { it.copy(listTab = 0) } }
                "fav" -> { openPanel(Panel.LIST); _ui.update { it.copy(listTab = 1.coerceAtMost(it.tabs.size - 1), listIndex = 0) } }
                "search" -> openPanel(Panel.SEARCH)
                "lang" -> openPanel(Panel.OPTIONS)
                "signal" -> openPanel(Panel.SIGNAL)
                "settings" -> _ui.update { it.copy(panel = Panel.SETTINGS, settingsIndex = 0) }
                "scan" -> startScan()
            }
            isBack(code) || code == KeyEvent.KEYCODE_MENU -> closePanel()
            else -> digitOf(code)?.let { d -> closePanel(); digit(d) } ?: return globalKey(code)
        }
        return true
    }

    private fun onSearchKey(code: Int, unicode: Int): Boolean {
        val st = _ui.value
        val s = st.search
        val keys = Keyboard.KEYS
        val c = Keyboard.COLUMNS
        digitOf(code)?.let { d -> typeSearch(s.query + d); return true }
        if (unicode > 0 && !isOk(code)) {
            val ch = unicode.toChar()
            if (ch.isLetterOrDigit() || ch == ' ') { typeSearch(s.query + ch.uppercaseChar()); return true }
        }
        if (code == KeyEvent.KEYCODE_DEL) { typeSearch(s.query.dropLast(1)); return true }
        if (s.inResults) {
            when {
                code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(search = s.copy(resultIndex = (s.resultIndex - 1).coerceAtLeast(0))) }
                code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(search = s.copy(resultIndex = (s.resultIndex + 1).coerceAtMost((s.results.size - 1).coerceAtLeast(0)))) }
                code == KeyEvent.KEYCODE_DPAD_LEFT -> _ui.update { it.copy(search = s.copy(inResults = false)) }
                isOk(code) -> s.results.getOrNull(s.resultIndex)?.let { closePanel(); tune(it, null) }
                isBack(code) -> _ui.update { it.copy(search = s.copy(inResults = false)) }
                else -> return false
            }
            return true
        }
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT -> if (s.keyIndex % c != 0) _ui.update { it.copy(search = s.copy(keyIndex = s.keyIndex - 1)) }
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (s.keyIndex % c == c - 1 || s.keyIndex == keys.size - 1) {
                    if (s.results.isNotEmpty()) _ui.update { it.copy(search = s.copy(inResults = true, resultIndex = s.resultIndex.coerceIn(0, s.results.size - 1))) }
                } else _ui.update { it.copy(search = s.copy(keyIndex = s.keyIndex + 1)) }
            }
            code == KeyEvent.KEYCODE_DPAD_UP -> if (s.keyIndex >= c) _ui.update { it.copy(search = s.copy(keyIndex = s.keyIndex - c)) }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(search = s.copy(keyIndex = (s.keyIndex + c).coerceAtMost(keys.size - 1))) }
            isOk(code) -> when (val k = keys[s.keyIndex]) {
                Keyboard.SPACE -> typeSearch(s.query + " ")
                Keyboard.DEL -> typeSearch(s.query.dropLast(1))
                Keyboard.CLEAR -> typeSearch("")
                else -> typeSearch(s.query + k)
            }
            isBack(code) -> if (s.query.isNotEmpty()) typeSearch(s.query.dropLast(1)) else closePanel()
            else -> return globalKey(code)
        }
        return true
    }

    private fun typeSearch(q: String) {
        val query = q.take(24)
        val chans = _ui.value.channels
        val results = if (query.isBlank()) chans.take(40) else {
            val digits = query.trim().all { it.isDigit() }
            val n = LineupKeys.norm(query, dropFiller = false)
            chans.filter { c ->
                (digits && c.feeds.any { f -> f.numbers.any { it.toString().startsWith(query.trim()) } }) ||
                    LineupKeys.norm(c.name, dropFiller = false).contains(n) ||
                    c.genre.label.lowercase().contains(query.trim().lowercase())
            }.sortedBy { c -> if (LineupKeys.norm(c.name, dropFiller = false).startsWith(n)) 0 else 1 }
        }
        _ui.update { it.copy(search = it.search.copy(query = query, results = results, resultIndex = 0)) }
    }

    private fun onSettingsKey(code: Int): Boolean {
        val st = _ui.value
        val i = st.settingsIndex
        val n = SettingRows.ROWS.size
        when {
            code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(settingsIndex = (i - 1 + n) % n) }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(settingsIndex = (i + 1) % n) }
            code == KeyEvent.KEYCODE_DPAD_LEFT -> changeSetting(i, -1)
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> changeSetting(i, +1)
            isOk(code) -> changeSetting(i, +1, ok = true)
            isBack(code) -> _ui.update { it.copy(panel = Panel.MENU) }
            else -> return globalKey(code)
        }
        return true
    }

    private fun <T> cycle(list: List<T>, cur: T, d: Int): T {
        val i = list.indexOf(cur).let { if (it < 0) 0 else it }
        return list[(i + d + list.size) % list.size]
    }

    private fun changeSetting(row: Int, d: Int, ok: Boolean = false) {
        val s = _ui.value.settings
        viewModelScope.launch {
            when (row) {
                0 -> prefs.setStyle(cycle(UiStyle.entries, s.style, d))
                1 -> prefs.setDefaultLanguage(cycle(SettingRows.LANGUAGES, s.defaultLanguage, d))
                2 -> prefs.setBannerSeconds(cycle(SettingRows.BANNER, s.bannerSeconds, d))
                3 -> {
                    prefs.setAspect(cycle(AspectFit.entries, s.aspect, d))
                }
                4 -> prefs.setClock24(!s.clock24h)
                5 -> prefs.setReducedMotion(!s.reducedMotion)
                6 -> prefs.setSoftwareDecoder(!s.softwareDecoder)
                7 -> {
                    val m = cycle(SettingRows.SLEEP, _ui.value.sleepMinutes, d)
                    _ui.update { it.copy(sleepMinutes = m, sleepAt = if (m == 0) null else System.currentTimeMillis() + m * 60_000L) }
                    toast(if (m == 0) "Sleep timer off" else "Sleep in $m minutes")
                }
                8 -> if (ok) _ui.update { it.copy(panel = Panel.PIN, pinReturn = Panel.SETTINGS, pin = PinState(PinPurpose.CHANGE_OLD)) }
                9 -> if (ok) { prefs.clearFavourites(); toast("Favourites cleared") }
                10 -> if (ok) startScan()
                else -> Unit
            }
        }
    }

    private fun onSignalKey(code: Int): Boolean {
        val st = _ui.value
        val count = tuner.state.value.transponderCount
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(signalIndex = (st.signalIndex - 1).coerceAtLeast(0)) }
            code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(signalIndex = (st.signalIndex + 1).coerceAtMost((count - 1).coerceAtLeast(0))) }
            isOk(code) -> if (count > 0) { tuner.selectTransponder(st.signalIndex + 1); toast("Transponder ${st.signalIndex + 1}") }
            isBack(code) || code == KeyEvent.KEYCODE_PROG_BLUE -> closePanel()
            else -> return globalKey(code)
        }
        return true
    }

    private fun onOptionsKey(code: Int): Boolean {
        val st = _ui.value
        val n = st.options.size
        when {
            code == KeyEvent.KEYCODE_DPAD_UP -> _ui.update { it.copy(optionsIndex = if (n == 0) 0 else (st.optionsIndex - 1 + n) % n) }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(optionsIndex = if (n == 0) 0 else (st.optionsIndex + 1) % n) }
            isOk(code) -> {
                val o = st.options.getOrNull(st.optionsIndex) ?: return true
                val ch = st.current ?: return true
                when (o.kind) {
                    OptionItem.Kind.LANGUAGE -> { closePanel(); if (o.payload != st.language) setLanguage(ch, o.payload as String) }
                    OptionItem.Kind.AUDIO -> { closePanel(); (o.payload as? AudioOption)?.let { tuner.selectAudio(it); toast("Audio: ${it.label}") } }
                    OptionItem.Kind.FAVOURITE -> {
                        viewModelScope.launch { prefs.toggleFavourite(ch.id) }
                        toast(if (ch.id in st.favourites) "Removed from Favourites" else "Added to Favourites")
                        closePanel()
                    }
                    OptionItem.Kind.LOCK -> _ui.update { it.copy(panel = Panel.PIN, pinReturn = Panel.NONE, pin = PinState(PinPurpose.TOGGLE_LOCK, channelId = ch.id)) }
                    OptionItem.Kind.RETUNE -> { closePanel(); tuner.retune(); showBanner() }
                    OptionItem.Kind.SIGNAL -> openPanel(Panel.SIGNAL)
                }
            }
            isBack(code) || code == KeyEvent.KEYCODE_DPAD_LEFT -> closePanel()
            else -> return globalKey(code)
        }
        return true
    }

    private fun onExitKey(code: Int): Boolean {
        val st = _ui.value
        when {
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> _ui.update { it.copy(exitIndex = 1 - st.exitIndex) }
            isOk(code) -> if (st.exitIndex == 1) { tuner.stop(); _events.tryEmit(TvEvent.Finish) } else closePanel()
            isBack(code) -> closePanel()
        }
        return true
    }

    private fun onPinKey(code: Int): Boolean {
        val st = _ui.value
        val p = st.pin
        digitOf(code)?.let { d ->
            val entered = p.entered + d
            if (entered.length < 4) { _ui.update { it.copy(pin = p.copy(entered = entered, error = false)) }; return true }
            submitPin(entered)
            return true
        }
        when {
            code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_DPAD_LEFT -> _ui.update { it.copy(pin = p.copy(entered = p.entered.dropLast(1))) }
            isBack(code) -> _ui.update { it.copy(panel = it.pinReturn) }
        }
        return true
    }

    private fun submitPin(entered: String) {
        val st = _ui.value
        val p = st.pin
        val correct = entered == st.settings.pin
        when (p.purpose) {
            PinPurpose.UNLOCK -> if (correct) {
                val ch = st.channels.firstOrNull { it.id == p.channelId }
                _ui.update { it.copy(unlocked = it.unlocked + (p.channelId ?: ""), panel = Panel.NONE) }
                ch?.let { tune(it, p.language) }
            } else wrongPin()
            PinPurpose.TOGGLE_LOCK -> if (correct) {
                val id = p.channelId ?: return
                val wasLocked = id in st.settings.locked
                viewModelScope.launch { prefs.toggleLock(id) }
                _ui.update { it.copy(panel = Panel.NONE, unlocked = it.unlocked + id) }
                toast(if (wasLocked) "Channel unlocked" else "Channel locked")
            } else wrongPin()
            PinPurpose.CHANGE_OLD -> if (correct) _ui.update { it.copy(pin = PinState(PinPurpose.CHANGE_NEW)) } else wrongPin()
            PinPurpose.CHANGE_NEW -> {
                viewModelScope.launch { prefs.setPin(entered) }
                _ui.update { it.copy(panel = Panel.SETTINGS) }
                toast("Parental PIN changed")
            }
        }
    }

    private fun wrongPin() {
        _ui.update { it.copy(pin = it.pin.copy(entered = "", error = true)) }
    }

    // ---------------------------------------------------------------- lifecycle

    fun onStop() { tuner.stop() }

    fun onStart() {
        val st = _ui.value
        if (st.screen == Screen.LIVE && st.panel != Panel.PIN) st.current?.let { tune(it, st.language, showBanner = true) }
    }

    override fun onCleared() {
        tuner.release()
        super.onCleared()
    }

    companion object {
        const val BOOT_MS = 3_200L
        const val DIGIT_TIMEOUT_MS = 1_800L
        const val ZAP_DEBOUNCE_MS = 450L
        const val HALF_HOUR = 30 * 60 * 1000L
        const val GUIDE_SPAN = 2 * 60 * 60 * 1000L
    }
}
