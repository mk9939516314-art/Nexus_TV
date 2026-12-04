package com.nexustv.player.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexustv.player.tv.Reminder
import com.nexustv.player.tv.TvUiState
import com.nexustv.player.tv.TvViewModel

private val CH_COL = 210.dp
private val GRID_W = 700.dp
private val ROW_H = 40.dp
private const val VISIBLE_ROWS = 7

@Composable
fun BoxScope.GuidePanel(st: TvUiState) {
    val now = rememberNow(30_000)
    val g = st.guide
    val rows = st.guideChannels
    val span = TvViewModel.GUIDE_SPAN
    val ws = g.windowStart
    val focusedCh = rows.getOrNull(g.row)
    val focusedProg = st.programmesFor(focusedCh).firstOrNull { it.start <= g.focusTime && it.stop > g.focusTime }
    val reminders = st.settings.reminders

    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 22.dp, end = 24.dp, bottom = 16.dp)) {
        // Header: details of the focused programme (left), mini TV sits top-right.
        Row(Modifier.height(MINI_H)) {
            Column(Modifier.weight(1f).fillMaxHeight().styledPanel(RoundedCornerShape(22.dp)).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TV Guide", style = Nx.t(20, FontWeight.Bold))
                    Spacer(Modifier.width(12.dp))
                    Badge(st.tabs.getOrNull(g.tab)?.label ?: "All Channels", Nx.Red)
                    Spacer(Modifier.weight(1f))
                    Text("${timeText(now, st.settings.clock24h)}  ${dateText(now)}", style = Nx.t(11, color = Nx.Dim))
                }
                Spacer(Modifier.height(10.dp))
                if (focusedCh != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChannelLogo(focusedCh, 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(focusedProg?.title ?: focusedCh.name, style = Nx.t(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                focusedProg?.let { "${timeText(it.start, st.settings.clock24h)} – ${timeText(it.stop, st.settings.clock24h)}  •  ${focusedCh.number} ${focusedCh.name}" }
                                    ?: "${focusedCh.number}  ${focusedCh.name}  •  Programme information not available",
                                style = Nx.t(11, color = Nx.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (focusedProg != null && Reminder(focusedCh.id, focusedProg.start, focusedProg.title).key in reminders) {
                                Text("⏰ Reminder set", style = Nx.t(11, FontWeight.Bold, Nx.Gold))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(focusedProg?.description ?: "", style = Nx.t(11, color = Nx.Faint), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(MINI_W + 26.dp))
        }
        Spacer(Modifier.height(14.dp))
        // Time ruler
        Row {
            Spacer(Modifier.width(CH_COL))
            Box(Modifier.width(GRID_W).height(22.dp)) {
                for (k in 0 until 4) {
                    val t = ws + k * TvViewModel.HALF_HOUR
                    Text(timeText(t, st.settings.clock24h), style = Nx.t(11, FontWeight.Bold, Nx.Dim), modifier = Modifier.offset(GRID_W * (k / 4f)))
                }
            }
        }
        // Rows
        val first = (g.row - VISIBLE_ROWS / 2).coerceIn(0, (rows.size - VISIBLE_ROWS).coerceAtLeast(0))
        Box {
            Column {
                for (ri in first until minOf(rows.size, first + VISIBLE_ROWS)) {
                    val ch = rows[ri]
                    val rowFocused = ri == g.row
                    Row(Modifier.height(ROW_H).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.width(CH_COL - 6.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp))
                                .background(if (rowFocused) Nx.Violet.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.05f))
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(ch.number.toString().padStart(3, '0'), style = Nx.t(12, FontWeight.Black, Nx.Gold, mono = true), modifier = Modifier.width(36.dp))
                            ChannelLogo(ch, 26.dp, corner = 6.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(ch.name, style = Nx.t(12, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.width(GRID_W).fillMaxHeight()) {
                            val progs = st.programmesFor(ch).filter { it.stop > ws && it.start < ws + span }
                            if (progs.isEmpty()) {
                                GuideCell(0.dp, GRID_W, "No information", rowFocused, false)
                            } else {
                                progs.forEach { p ->
                                    val x0 = GRID_W * ((maxOf(p.start, ws) - ws).toFloat() / span)
                                    val x1 = GRID_W * ((minOf(p.stop, ws + span) - ws).toFloat() / span)
                                    val f = rowFocused && p.start <= g.focusTime && p.stop > g.focusTime
                                    val rem = Reminder(ch.id, p.start, p.title).key in reminders
                                    GuideCell(x0, x1 - x0, (if (rem) "⏰ " else "") + p.title, f, p.start <= now && p.stop > now)
                                }
                            }
                        }
                    }
                }
            }
            // now line
            if (now in ws until ws + span) {
                val x = CH_COL + GRID_W * ((now - ws).toFloat() / span)
                Box(Modifier.offset(x).width(2.dp).height(ROW_H * VISIBLE_ROWS).background(Brush.verticalGradient(listOf(Nx.Magenta, Nx.Magenta.copy(alpha = 0.2f)))))
            }
        }
        Spacer(Modifier.weight(1f))
        KeyHints(null to "▲▼ Channel", null to "◀▶ Time", Nx.Red to "Genre", null to "OK Watch / Set reminder", null to "BACK Close")
    }
}

@Composable
private fun GuideCell(x: Dp, w: Dp, title: String, focused: Boolean, live: Boolean) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier.offset(x).width((w - 3.dp).coerceAtLeast(4.dp)).fillMaxHeight().clip(shape)
            .background(
                when {
                    focused -> Brush.horizontalGradient(listOf(Nx.Violet, Nx.Cyan.copy(alpha = 0.8f)))
                    live -> Brush.horizontalGradient(listOf(Color(0xFF1F2A52), Color(0xFF1A2244)))
                    else -> Brush.horizontalGradient(listOf(Color(0xFF141B33), Color(0xFF121830)))
                },
            )
            .then(if (focused) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.8f), shape) else Modifier.border(1.dp, Color.White.copy(alpha = 0.06f), shape))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title, style = Nx.t(11, if (focused) FontWeight.Bold else FontWeight.Medium, if (focused) Color.White else Nx.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Suppress("unused")
private fun Modifier.guideRowWidth(): Modifier = this.fillMaxWidth().size(1.dp)
