package com.nexustv.player.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexustv.player.BuildConfig
import com.nexustv.player.lineup.TvChannel
import com.nexustv.player.tv.MenuItems
import com.nexustv.player.tv.PinPurpose
import com.nexustv.player.tv.SettingRows
import com.nexustv.player.tv.TvUiState
import kotlin.math.max

// ------------------------------------------------------------------ channel list (OK key)

@Composable
fun BoxScope.ChannelListPanel(st: TvUiState) {
    val tab = st.tabs.getOrNull(st.listTab)
    val items = tab?.channels.orEmpty()
    val state = rememberLazyListState()
    LaunchedEffect(st.listIndex, st.listTab) {
        val target = max(0, st.listIndex - 4)
        if (LocalReducedMotionValue.reduced) state.scrollToItem(target) else state.animateScrollToItem(target)
    }
    val now = rememberNow(30_000)
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(start = 22.dp, top = 22.dp, bottom = 22.dp).width(430.dp).fillMaxHeight()
                .styledPanel(RoundedCornerShape(26.dp)).padding(vertical = 14.dp),
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("◀", style = Nx.t(14, FontWeight.Bold, Nx.Faint))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(tab?.label ?: "Channels", style = Nx.t(18, FontWeight.Bold))
                    Text("${items.size} channels  •  ${st.listTab + 1}/${st.tabs.size}", style = Nx.t(10, color = Nx.Dim))
                }
                Text("▶", style = Nx.t(14, FontWeight.Bold, Nx.Faint))
            }
            Spacer(Modifier.height(10.dp))
            if (items.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(if (st.listTab == 1) "No favourites yet.\nPress YELLOW on a channel to add it." else "No channels", style = Nx.t(13, color = Nx.Dim), textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(Modifier.weight(1f), state = state) {
                    itemsIndexed(items, key = { _, c -> c.id }) { i, c ->
                        ChannelRow(c, i == st.listIndex, c.id == st.current?.id, c.id in st.favourites, st.nowNext(c, now).first?.title)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            KeyHints(null to "▲▼ Select", null to "◀▶ Genre", Nx.Yellow to "Favourite", null to "OK Watch", modifier = Modifier.padding(horizontal = 16.dp))
        }
        Spacer(Modifier.width(18.dp))
        items.getOrNull(st.listIndex)?.let { c ->
            Column(Modifier.padding(top = 22.dp).width(300.dp).styledPanel(RoundedCornerShape(22.dp)).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChannelLogo(c, 58.dp, corner = 14.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        ChannelNumber(c.number, 20)
                        Text(c.name, style = Nx.t(15, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (c.hd) Badge("HD", Nx.Gold)
                    Badge(c.genre.label, Nx.Cyan)
                    if (c.fta) Badge("FREE", Nx.Green)
                }
                Spacer(Modifier.height(10.dp))
                Text("Languages", style = Nx.t(10, FontWeight.Bold, Nx.Faint))
                Text(c.feeds.joinToString("  •  ") { "${it.language} ${it.numbers.min()}" }, style = Nx.t(12, color = Nx.Dim))
                Spacer(Modifier.height(10.dp))
                ProgrammeLine(st.nowNext(c, now).first, now, st.settings.clock24h)
            }
        }
    }
}

/** Mirrors the reduced-motion flag for use in effects (which can't read composition locals). */
object LocalReducedMotionValue { @Volatile var reduced = false }

@Composable
private fun ChannelRow(c: TvChannel, focused: Boolean, playing: Boolean, fav: Boolean, now: String?) {
    val s = focusScale(focused, 1.03f)
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp).scaled(s)
            .clip(shape)
            .background(if (focused) Brush.horizontalGradient(listOf(Nx.Violet.copy(alpha = 0.55f), Nx.Cyan.copy(alpha = 0.25f))) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
            .focusRing(focused, shape, 1.5.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(c.number.toString().padStart(3, '0'), style = Nx.t(14, FontWeight.Black, if (focused) Nx.Text else Nx.Gold, mono = true), modifier = Modifier.width(44.dp))
        ChannelLogo(c, 34.dp, corner = 9.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = Nx.t(13, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now != null) Text(now, style = Nx.t(10, color = Nx.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (c.feeds.size > 1) { Badge("${c.feeds.size} LANG", Nx.Green); Spacer(Modifier.width(4.dp)) }
        if (c.hd) { Badge("HD", Nx.Gold); Spacer(Modifier.width(4.dp)) }
        if (fav) Text("★", style = Nx.t(12, color = Nx.Magenta))
        if (playing) { Spacer(Modifier.width(4.dp)); Box(Modifier.size(7.dp).clip(CircleShape).background(Nx.Green)) }
    }
}

// ------------------------------------------------------------------ main menu (clay tiles)

private val menuIcons: List<ImageVector> = listOf(
    Icons.Rounded.LiveTv, Icons.Rounded.CalendarMonth, Icons.Rounded.FormatListNumbered,
    Icons.Rounded.Favorite, Icons.Rounded.Search, Icons.Rounded.Translate,
    Icons.Rounded.SignalCellularAlt, Icons.Rounded.Settings, Icons.Rounded.SettingsInputAntenna,
)
private val menuColors = listOf(
    Color(0xFF5B3CF5), Color(0xFF0FA3B1), Color(0xFF2F6BFF),
    Color(0xFFE23D8B), Color(0xFF7A4DFF), Color(0xFF13A86B),
    Color(0xFFDA7B1A), Color(0xFF475073), Color(0xFFB0306A),
)

@Composable
fun BoxScope.MenuPanel(st: TvUiState) {
    val now = rememberNow()
    Column(Modifier.fillMaxSize().padding(start = 40.dp, top = 30.dp, end = 40.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("NEXUS", style = Nx.t(30, FontWeight.Black).copy(brush = Nx.AccentH))
                Text(greeting(now), style = Nx.t(14, color = Nx.Dim))
                Spacer(Modifier.height(4.dp))
                Text("${timeText(now, st.settings.clock24h)}  •  ${dateText(now)}", style = Nx.t(12, FontWeight.SemiBold, Nx.Faint))
                Spacer(Modifier.height(10.dp))
                st.current?.let { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Nx.Red))
                        Spacer(Modifier.width(6.dp))
                        Text("Now watching  ${c.number}  ${c.name}", style = Nx.t(12, FontWeight.Medium, Nx.Dim))
                    }
                }
            }
            Spacer(Modifier.width(MINI_W + 20.dp))
        }
        Spacer(Modifier.height(30.dp))
        val rows = MenuItems.ITEMS.chunked(MenuItems.COLUMNS)
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            rows.forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEachIndexed { c, item ->
                        val i = r * MenuItems.COLUMNS + c
                        MenuTile(item.first, menuIcons[i], menuColors[i], i == st.menuIndex, menuSub(item.second, st))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        KeyHints(null to "◀ ▲ ▼ ▶ Move", null to "OK Open", null to "BACK Return to TV")
    }
}

private fun menuSub(id: String, st: TvUiState): String = when (id) {
    "live" -> st.current?.let { "${it.number} ${it.name}" } ?: "Watch TV"
    "list" -> "${st.channels.size} channels"
    "fav" -> "${st.channels.count { it.id in st.favourites }} saved"
    "guide" -> "What's on"
    "search" -> "Find a channel"
    "lang" -> st.language ?: "Hindi"
    "signal" -> "Transponder status"
    "settings" -> "Receiver setup"
    "scan" -> "Re-scan channels"
    else -> ""
}

private fun greeting(now: Long): String {
    val h = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
    return when (h) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
}

@Composable
private fun MenuTile(label: String, icon: ImageVector, color: Color, focused: Boolean, sub: String) {
    val s = focusScale(focused, 1.08f)
    Box(
        Modifier.size(178.dp, 92.dp).scaled(s).clay(if (focused) lighten(color, 0.08f) else darken(color, 0.35f), 24.dp, lifted = focused)
            .then(if (focused) Modifier.border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(24.dp)) else Modifier)
            .padding(14.dp),
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = if (focused) 1f else 0.8f), modifier = Modifier.size(28.dp))
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(label, style = Nx.t(14, FontWeight.Bold))
            Text(sub, style = Nx.t(10, color = Color.White.copy(alpha = 0.75f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ------------------------------------------------------------------ options drawer (RIGHT key)

@Composable
fun BoxScope.OptionsPanel(st: TvUiState) {
    val ch = st.current
    Column(
        Modifier.align(Alignment.CenterEnd).padding(22.dp).width(320.dp).fillMaxHeight()
            .styledPanel(RoundedCornerShape(26.dp)).padding(18.dp),
    ) {
        Text("Options", style = Nx.t(20, FontWeight.Bold))
        if (ch != null) Text("${ch.number}  ${ch.name}", style = Nx.t(11, color = Nx.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        Text("AUDIO LANGUAGE", style = Nx.t(10, FontWeight.Black, Nx.Faint))
        Spacer(Modifier.height(6.dp))
        st.options.forEachIndexed { i, o ->
            if (i > 0 && o.kind.ordinal >= 2 && st.options[i - 1].kind.ordinal < 2) {
                Spacer(Modifier.height(12.dp))
                Text("CHANNEL", style = Nx.t(10, FontWeight.Black, Nx.Faint))
                Spacer(Modifier.height(6.dp))
            }
            val focused = i == st.optionsIndex
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).scaled(focusScale(focused, 1.03f))
                    .then(if (focused) Modifier.neu(14.dp) else Modifier)
                    .focusRing(focused, shape, 1.5.dp)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (o.kind.ordinal < 2) {
                    Box(Modifier.size(14.dp).clip(CircleShape).border(2.dp, if (o.selected) Nx.Green else Nx.Faint, CircleShape).padding(3.dp)) {
                        if (o.selected) Box(Modifier.fillMaxSize().clip(CircleShape).background(Nx.Green))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Text(o.label, style = Nx.t(13, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                if (o.value.isNotEmpty()) Text(o.value, style = Nx.t(10, color = Nx.Dim))
            }
        }
        Spacer(Modifier.weight(1f))
        KeyHints(Nx.Green to "Quick switch", null to "OK Select", null to "BACK Close")
    }
}

// ------------------------------------------------------------------ exit / pin / standby

@Composable
fun BoxScope.ExitDialog(st: TvUiState) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
    Column(
        Modifier.align(Alignment.Center).width(400.dp).styledPanel(RoundedCornerShape(28.dp)).padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(54.dp).clay(Nx.Violet, 27.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.LiveTv, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Do you want to exit?", style = Nx.t(20, FontWeight.Bold))
        Spacer(Modifier.height(6.dp))
        Text("TV will stop playing.", style = Nx.t(12, color = Nx.Dim))
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DialogButton("No, keep watching", st.exitIndex == 0, Nx.Green)
            DialogButton("Yes, exit", st.exitIndex == 1, Nx.Red)
        }
    }
}

@Composable
private fun DialogButton(label: String, focused: Boolean, color: Color) {
    Box(
        Modifier.size(170.dp, 46.dp).scaled(focusScale(focused, 1.07f))
            .then(if (focused) Modifier.clay(darken(color, 0.25f), 23.dp, lifted = true) else Modifier.neu(23.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Nx.t(13, FontWeight.Bold, if (focused) Color.White else Nx.Dim))
    }
}

@Composable
fun BoxScope.PinDialog(st: TvUiState) {
    val p = st.pin
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)))
    Column(
        Modifier.align(Alignment.Center).width(380.dp).styledPanel(RoundedCornerShape(28.dp)).padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🔒", style = Nx.t(30))
        Spacer(Modifier.height(8.dp))
        Text(
            when (p.purpose) {
                PinPurpose.UNLOCK -> "Channel Locked"
                PinPurpose.TOGGLE_LOCK -> "Parental Control"
                PinPurpose.CHANGE_OLD -> "Enter Current PIN"
                PinPurpose.CHANGE_NEW -> "Enter New PIN"
            },
            style = Nx.t(19, FontWeight.Bold),
        )
        Spacer(Modifier.height(4.dp))
        Text(if (p.error) "Wrong PIN. Try again." else "Enter 4-digit PIN using number keys", style = Nx.t(12, color = if (p.error) Nx.Red else Nx.Dim))
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (i in 0 until 4) {
                Box(Modifier.size(48.dp, 56.dp).neu(14.dp, pressed = true), contentAlignment = Alignment.Center) {
                    if (i < p.entered.length) Box(Modifier.size(14.dp).clip(CircleShape).background(Nx.AccentH))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Default PIN is 0000", style = Nx.t(10, color = Nx.Faint))
        Spacer(Modifier.height(8.dp))
        KeyHints(null to "0-9 Enter", null to "◀ Delete", null to "BACK Cancel")
    }
}

@Composable
fun BoxScope.Standby(st: TvUiState) {
    val now = rememberNow()
    Box(Modifier.fillMaxSize().background(Color.Black))
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(timeText(now, st.settings.clock24h), style = Nx.t(64, FontWeight.Thin, Nx.Dim))
        Text("STANDBY", style = Nx.t(12, FontWeight.Black, Nx.Red))
        Spacer(Modifier.height(10.dp))
        Text("Press any key to resume", style = Nx.t(12, color = Nx.Faint))
    }
}

// ------------------------------------------------------------------ settings

@Composable
fun BoxScope.SettingsPanel(st: TvUiState) {
    val s = st.settings
    val values = listOf(
        s.style.label, s.defaultLanguage, "${s.bannerSeconds} sec", s.aspect.label, if (s.clock24h) "24 hour" else "12 hour",
        if (s.reducedMotion) "Reduced" else "Full", if (s.softwareDecoder) "Software" else "Hardware",
        if (st.sleepMinutes == 0) "Off" else "${st.sleepMinutes} min", "OK ▸", "OK ▸", "OK ▸", "v${BuildConfig.VERSION_NAME}",
    )
    val help = listOf(
        "Look of menus and banners. Try all six: Liquid Glass, Glassmorphism, Aurora, Neumorphism, Claymorphism, Skeuomorphic.",
        "Language chosen first on channels that broadcast in several languages.",
        "How long the channel banner stays after changing channel.",
        "How the picture fills your TV screen.",
        "Clock style in banner, guide and menu.",
        "Reduce motion for slower TV boxes.",
        "Switch to software decoding if a channel shows a black picture.",
        "Switch the TV to standby after this time.",
        "Change the 4-digit PIN used for locked channels.",
        "Remove all channels from Favourites.",
        "Search again for all available channels.",
        "NEXUS TV receiver software.",
    )
    Column(
        Modifier.padding(start = 30.dp, top = 26.dp, bottom = 22.dp).width(520.dp).fillMaxHeight()
            .styledPanel(RoundedCornerShape(26.dp)).padding(18.dp),
    ) {
        Text("Settings", style = Nx.t(22, FontWeight.Bold))
        Text("Receiver setup", style = Nx.t(11, color = Nx.Dim))
        Spacer(Modifier.height(12.dp))
        SettingRows.ROWS.forEachIndexed { i, label ->
            val focused = i == st.settingsIndex
            val shape = RoundedCornerShape(12.dp)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 1.dp).scaled(focusScale(focused, 1.02f)).clip(shape)
                    .background(if (focused) Nx.Violet.copy(alpha = 0.35f) else Color.Transparent)
                    .focusRing(focused, shape, 1.5.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = Nx.t(13, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                if (focused && values[i].startsWith("OK").not() && i != SettingRows.ROWS.lastIndex) Text("◀  ", style = Nx.t(11, color = Nx.Cyan))
                Text(values[i], style = Nx.t(12, FontWeight.Bold, if (focused) Nx.Text else Nx.Cyan))
                if (focused && values[i].startsWith("OK").not() && i != SettingRows.ROWS.lastIndex) Text("  ▶", style = Nx.t(11, color = Nx.Cyan))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(help.getOrElse(st.settingsIndex) { "" }, style = Nx.t(11, color = Nx.Dim), maxLines = 2)
        Spacer(Modifier.height(8.dp))
        KeyHints(null to "▲▼ Select", null to "◀▶ Change", null to "BACK Menu")
    }
}

val MINI_W = 300.dp
val MINI_H = 169.dp

@Composable
fun MiniBezel(modifier: Modifier = Modifier) {
    // Skeuomorphic TV bezel drawn around the mini picture.
    Box(modifier.offset((-6).dp, (-6).dp).size(MINI_W + 12.dp, MINI_H + 12.dp).border(6.dp, Brush.verticalGradient(listOf(Color(0xFF545B6B), Color(0xFF1A1D25), Color(0xFF3B404D))), RoundedCornerShape(10.dp)))
}
