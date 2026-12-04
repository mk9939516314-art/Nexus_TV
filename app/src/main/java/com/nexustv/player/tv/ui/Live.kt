package com.nexustv.player.tv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexustv.player.data.db.ProgrammeEntity
import com.nexustv.player.tv.SignalPhase
import com.nexustv.player.tv.SignalState
import com.nexustv.player.tv.TvUiState

@Composable
fun BoxScope.LiveOverlays(st: TvUiState, signal: SignalState) {
    val now = rememberNow()
    val reduced = LocalReducedMotion.current

    // Number entry OSD, top right, neumorphic digit wells.
    AnimatedVisibility(
        visible = st.digits.isNotEmpty(),
        enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
        exit = fadeOut(tween(160)),
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 26.dp, end = 30.dp),
    ) {
        NumberOsd(st.digits)
    }

    // Channel info banner.
    AnimatedVisibility(
        visible = st.bannerVisible && st.panel == com.nexustv.player.tv.Panel.NONE,
        enter = slideInVertically(tween(if (reduced) 0 else 280)) { it / 2 } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(if (reduced) 0 else 240)) { it / 2 } + fadeOut(tween(200)),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Banner(st, signal, now)
    }

    // Clock while the banner is up.
    AnimatedVisibility(
        visible = st.bannerVisible && st.panel == com.nexustv.player.tv.Panel.NONE && st.digits.isEmpty(),
        enter = fadeIn(), exit = fadeOut(),
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 28.dp),
    ) {
        Column(Modifier.styledPanel(RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.End) {
            Text(timeText(now, st.settings.clock24h), style = Nx.t(20, FontWeight.Bold))
            Text(dateText(now), style = Nx.t(10, color = Nx.Dim))
        }
    }
}

@Composable
private fun NumberOsd(digits: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val pad = 4 - digits.length
        for (i in 0 until 4) {
            val shown = if (i >= pad) digits[i - pad].toString() else "-"
            Box(Modifier.size(46.dp, 60.dp).neu(14.dp, pressed = true), contentAlignment = Alignment.Center) {
                Text(shown, style = Nx.t(34, FontWeight.Black, if (i < pad) Nx.Faint else Nx.Gold, mono = true))
            }
        }
    }
}

@Composable
private fun Banner(st: TvUiState, signal: SignalState, now: Long) {
    val ch = st.bannerChannel ?: return
    val isCurrent = ch.id == st.current?.id
    val (cur, next) = st.nowNext(ch, now)
    val lang = if (isCurrent) st.language ?: ch.defaultFeed.language else ch.defaultFeed.language
    val number = ch.feed(lang).numbers.minOrNull() ?: ch.number
    Column(
        Modifier
            .padding(horizontal = 26.dp, vertical = 20.dp)
            .fillMaxWidth()
            .styledPanel(RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(ch, 64.dp, corner = 16.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChannelNumber(number, 26)
                    Spacer(Modifier.width(12.dp))
                    Text(ch.name, style = Nx.t(22, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(10.dp))
                    if (ch.hd) Badge("HD", Nx.Gold)
                    Spacer(Modifier.width(5.dp))
                    Badge(ch.genre.short, Nx.Cyan)
                    if (ch.id in st.favourites) { Spacer(Modifier.width(5.dp)); Badge("★ FAV", Nx.Magenta) }
                    if (ch.id in st.settings.locked) { Spacer(Modifier.width(5.dp)); Badge("LOCKED", Nx.Red) }
                }
                Spacer(Modifier.height(6.dp))
                ProgrammeLine(cur, now, st.settings.clock24h)
            }
            Spacer(Modifier.width(16.dp))
            Column(horizontalAlignment = Alignment.End) {
                SignalBars(if (isCurrent) signal else SignalState())
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Nx.Green))
                    Spacer(Modifier.width(5.dp))
                    Text(if (ch.feeds.size > 1) "$lang  ▸ ${ch.feeds.size} languages" else lang, style = Nx.t(11, FontWeight.SemiBold, Nx.Dim))
                }
            }
        }
        if (next != null || st.bannerFull) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.18f), Color.Transparent))))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("NEXT", style = Nx.t(10, FontWeight.Black, Nx.Violet))
                Spacer(Modifier.width(10.dp))
                Text(next?.let { "${timeText(it.start, st.settings.clock24h)}  ${it.title}" } ?: "No information", style = Nx.t(12, color = Nx.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                KeyHints(Nx.Green to "Language", Nx.Red to "Favourites", null to "OK  Channel list", null to "◀ Menu   ▶ Options")
            }
            if (st.bannerFull && cur?.description != null) {
                Spacer(Modifier.height(8.dp))
                Text(cur.description, style = Nx.t(12, color = Nx.Dim), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun ProgrammeLine(p: ProgrammeEntity?, now: Long, h24: Boolean) {
    if (p == null) {
        Text("Live", style = Nx.t(13, FontWeight.Medium, Nx.Dim))
        return
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.title, style = Nx.t(14, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(10.dp))
            Text("${timeText(p.start, h24)} – ${timeText(p.stop, h24)}", style = Nx.t(11, color = Nx.Dim))
        }
        Spacer(Modifier.height(5.dp))
        val f = ((now - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth(0.7f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(f).height(4.dp).background(Nx.AccentH))
        }
    }
}

/** Five-bar signal meter derived from the tuner state. */
@Composable
fun SignalBars(s: SignalState) {
    val level = when (s.phase) {
        SignalPhase.PLAYING -> when {
            s.height >= 1080 -> 5
            s.height >= 720 -> 4
            s.height >= 480 -> 3
            else -> 3
        }
        SignalPhase.BUFFERING -> 2
        SignalPhase.TUNING -> 1
        else -> 0
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 1..5) {
            Box(
                Modifier.size(5.dp, (5 + i * 3).dp).clip(RoundedCornerShape(1.dp))
                    .background(if (i <= level) (if (level >= 4) Nx.Green else if (level >= 2) Nx.Yellow else Nx.Red) else Color.White.copy(alpha = 0.15f)),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            when (s.phase) {
                SignalPhase.PLAYING -> if (s.height > 0) "${s.height}p" else "LIVE"
                SignalPhase.TUNING -> "TUNING"
                SignalPhase.BUFFERING -> "BUFFER"
                SignalPhase.NO_SIGNAL -> "NO SIGNAL"
                SignalPhase.NO_NETWORK -> "OFFLINE"
                SignalPhase.IDLE -> ""
            },
            style = Nx.t(10, FontWeight.Bold, Nx.Dim, mono = true),
        )
    }
}

/** Full-screen states shown on the video plane: tuning spinner and DTH-style "no signal" card. */
@Composable
fun BoxScope.SignalStatus(st: TvUiState, signal: SignalState) {
    val ch = st.current ?: return
    when (signal.phase) {
        SignalPhase.TUNING, SignalPhase.BUFFERING -> Box(Modifier.align(Alignment.Center)) { TuningSpinner(signal.phase == SignalPhase.TUNING) }
        SignalPhase.NO_SIGNAL, SignalPhase.NO_NETWORK -> {
            AuroraBackground(intensity = 0.5f)
            Column(
                Modifier.align(Alignment.Center).width(420.dp).styledPanel(RoundedCornerShape(26.dp)).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ChannelLogo(ch, 70.dp, corner = 18.dp)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ChannelNumber(ch.feed(st.language).numbers.minOrNull() ?: ch.number, 20)
                    Spacer(Modifier.width(10.dp))
                    Text(ch.name, style = Nx.t(18, FontWeight.Bold))
                }
                Spacer(Modifier.height(14.dp))
                Text(if (signal.phase == SignalPhase.NO_NETWORK) "No Network" else "No Signal", style = Nx.t(24, FontWeight.Black, Nx.Red))
                Spacer(Modifier.height(6.dp))
                Text(signal.errorText ?: "", style = Nx.t(12, color = Nx.Dim))
                Spacer(Modifier.height(10.dp))
                Badge("Error ${signal.errorCode ?: "E-100"}", Nx.Red)
                Spacer(Modifier.height(14.dp))
                KeyHints(null to "▶ Options → Retune", null to "▲▼ Change channel")
            }
        }
        else -> Unit
    }
}

@Composable
private fun TuningSpinner(tuning: Boolean) {
    val reduced = LocalReducedMotion.current
    val t = rememberInfiniteTransition(label = "spin")
    val a = if (reduced) null else t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spinA")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(56.dp)) {
            val stroke = 5.dp.toPx()
            drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(Brush.sweepGradient(listOf(Nx.Cyan, Nx.Violet, Nx.Magenta, Nx.Cyan)), a?.value ?: 0f, 260f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        Spacer(Modifier.height(10.dp))
        Text(if (tuning) "Tuning…" else "Buffering…", style = Nx.t(12, FontWeight.SemiBold, Nx.Dim))
    }
}

@Composable
fun BoxScope.Toast(st: TvUiState) {
    AnimatedVisibility(
        visible = st.toast != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).styledPanel(RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Nx.AccentH))
            Spacer(Modifier.width(10.dp))
            Text(st.toast ?: "", style = Nx.t(13, FontWeight.SemiBold))
        }
    }
}

@Composable
fun BoxScope.ReminderPopup(st: TvUiState) {
    val r = st.reminderPopup ?: return
    val ch = st.channels.firstOrNull { it.id == r.channelId }
    Column(
        Modifier.align(Alignment.TopEnd).padding(24.dp).width(320.dp).clay(Color(0xFF3B2B8F), 24.dp, lifted = true).padding(18.dp),
    ) {
        Text("REMINDER", style = Nx.t(10, FontWeight.Black, Nx.Gold))
        Spacer(Modifier.height(6.dp))
        Text(r.title, style = Nx.t(16, FontWeight.Bold), maxLines = 2)
        Spacer(Modifier.height(4.dp))
        Text("Starting now on ${ch?.name ?: "your channel"}", style = Nx.t(12, color = Nx.Dim))
        Spacer(Modifier.height(10.dp))
        KeyHints(null to "OK  Watch now", null to "Any key  Dismiss")
    }
}

/** Thin progress canvas helper used by scan and signal screens. */
@Composable
fun Meter(fraction: Float, modifier: Modifier = Modifier, brush: Brush = Nx.AccentH) {
    Canvas(modifier.height(8.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = r)
        drawRoundRect(brush, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height), cornerRadius = r)
        drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent)), size = Size(size.width * fraction.coerceIn(0f, 1f), size.height / 2), cornerRadius = r, topLeft = Offset.Zero)
    }
}

@Composable
fun Modifier.panelBorder(): Modifier = this.border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))

@Composable
fun FullDim(alpha: Float = 0.55f) {
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = alpha), Color.Black.copy(alpha = alpha * 0.4f)))))
}
