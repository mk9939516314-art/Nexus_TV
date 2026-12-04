package com.nexustv.player.tv.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexustv.player.tv.Keyboard
import com.nexustv.player.tv.SignalPhase
import com.nexustv.player.tv.SignalState
import com.nexustv.player.tv.TvUiState
import kotlin.math.cos
import kotlin.math.sin

// ------------------------------------------------------------------ search with on-screen keyboard

@Composable
fun BoxScope.SearchPanel(st: TvUiState) {
    val s = st.search
    val reduced = LocalReducedMotion.current
    val blink = if (reduced) null else rememberInfiniteTransition(label = "caret").animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "caretA")
    Row(Modifier.fillMaxSize().padding(start = 26.dp, top = 24.dp, end = 26.dp, bottom = 20.dp)) {
        Column(Modifier.width(380.dp).fillMaxHeight().styledPanel(RoundedCornerShape(26.dp)).padding(18.dp)) {
            Text("Search", style = Nx.t(20, FontWeight.Bold))
            Spacer(Modifier.height(10.dp))
            // Query field: rendered text, never an editable widget, so letters can't skip or repeat.
            Row(
                Modifier.fillMaxWidth().height(44.dp).neu(14.dp, pressed = true).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (s.query.isEmpty()) "Channel name or number" else s.query, style = Nx.t(16, FontWeight.SemiBold, if (s.query.isEmpty()) Nx.Faint else Nx.Text), maxLines = 1)
                Box(Modifier.padding(start = 2.dp).width(2.dp).height(20.dp).background(Nx.Cyan.copy(alpha = if ((blink?.value ?: 0f) < 0.5f) 1f else 0f)))
            }
            Spacer(Modifier.height(14.dp))
            val rows = Keyboard.KEYS.chunked(Keyboard.COLUMNS)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                rows.forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        row.forEachIndexed { c, key ->
                            val i = r * Keyboard.COLUMNS + c
                            val focused = !s.inResults && i == s.keyIndex
                            val sc = focusScale(focused, 1.15f)
                            Box(
                                Modifier.size(42.dp).scaled(sc)
                                    .then(if (focused) Modifier.clay(Nx.Violet, 12.dp, lifted = true) else Modifier.neu(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(key, style = Nx.t(if (key.length > 1) 11 else 15, FontWeight.Bold, if (focused) Color.White else Nx.Dim))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            KeyHints(null to "0-9 type numbers", null to "▶ Results", null to "BACK Delete")
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = MINI_H + 14.dp).styledPanel(RoundedCornerShape(22.dp)).padding(14.dp)) {
            Text(if (s.query.isBlank()) "Popular channels" else "${s.results.size} results", style = Nx.t(13, FontWeight.Bold, Nx.Dim))
            Spacer(Modifier.height(8.dp))
            val first = (s.resultIndex - 3).coerceIn(0, (s.results.size - 7).coerceAtLeast(0))
            s.results.drop(first).take(7).forEachIndexed { k, c ->
                val i = first + k
                val focused = s.inResults && i == s.resultIndex
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).scaled(focusScale(focused, 1.03f)).clip(shape)
                        .background(if (focused) Nx.Violet.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.04f))
                        .focusRing(focused, shape, 1.5.dp).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(c.number.toString().padStart(3, '0'), style = Nx.t(13, FontWeight.Black, Nx.Gold, mono = true), modifier = Modifier.width(40.dp))
                    ChannelLogo(c, 30.dp, corner = 8.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = Nx.t(13, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.genre.label, style = Nx.t(10, color = Nx.Dim))
                    }
                    if (c.hd) Badge("HD", Nx.Gold)
                }
            }
            if (s.results.isEmpty()) Text("No channel found", style = Nx.t(13, color = Nx.Faint))
        }
    }
}

// ------------------------------------------------------------------ signal information (skeuomorphic)

@Composable
fun BoxScope.SignalPanel(st: TvUiState, sig: SignalState) {
    val ch = st.current
    val strength = when (sig.phase) {
        SignalPhase.PLAYING -> (0.62f + (sig.height.coerceAtMost(1080) / 1080f) * 0.33f).coerceAtMost(0.97f)
        SignalPhase.BUFFERING -> 0.45f
        SignalPhase.TUNING -> 0.2f
        else -> 0.03f
    }
    val quality = when (sig.phase) {
        SignalPhase.PLAYING -> (0.9f - ((sig.latencyMs ?: 400L).coerceAtMost(3000L) / 3000f) * 0.5f).coerceIn(0.3f, 0.98f)
        SignalPhase.BUFFERING -> 0.35f
        else -> 0.02f
    }
    Column(Modifier.fillMaxSize().padding(start = 26.dp, top = 24.dp, end = 26.dp, bottom = 20.dp)) {
        Row {
            Column(Modifier.weight(1f).height(MINI_H).metal(16.dp).padding(16.dp)) {
                Text("SIGNAL INFORMATION", style = Nx.t(16, FontWeight.Black, Color(0xFF14161C)))
                Spacer(Modifier.height(6.dp))
                Text(ch?.let { "CH ${it.feed(st.language).numbers.minOrNull() ?: it.number}  ${it.name}" } ?: "No channel", style = Nx.t(14, FontWeight.Bold, Color(0xFF1C1F27)))
                Text("Language: ${st.language ?: "-"}", style = Nx.t(11, FontWeight.SemiBold, Color(0xFF2A2E39)))
                Spacer(Modifier.weight(1f))
                LcdLine(
                    "TP ${sig.transponder}/${sig.transponderCount}  " +
                        (if (sig.height > 0) "${sig.width}x${sig.height}" else "---") +
                        "  ${sig.videoCodec?.uppercase() ?: "---"}  " + (if (sig.bitrate > 0) "${sig.bitrate / 1000} kbps" else "VBR"),
                )
            }
            Spacer(Modifier.width(MINI_W + 26.dp))
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Gauge("STRENGTH", strength, Modifier.weight(1f))
            Gauge("QUALITY", quality, Modifier.weight(1f))
            Column(Modifier.weight(1.4f).height(170.dp).metal(14.dp).padding(14.dp)) {
                Text("TUNER", style = Nx.t(11, FontWeight.Black, Color(0xFF14161C)))
                Spacer(Modifier.height(6.dp))
                InfoRow("Status", when (sig.phase) { SignalPhase.PLAYING -> "LOCKED"; SignalPhase.TUNING -> "SEARCHING"; SignalPhase.BUFFERING -> "WEAK"; SignalPhase.NO_SIGNAL -> "NO SIGNAL"; SignalPhase.NO_NETWORK -> "NO NETWORK"; SignalPhase.IDLE -> "IDLE" })
                InfoRow("Frame rate", if (sig.frameRate > 0) "%.0f fps".format(sig.frameRate) else "--")
                InfoRow("Audio", sig.audioCodec?.uppercase() ?: "--")
                InfoRow("Buffer", "%.1f s".format(sig.bufferedMs / 1000f))
                InfoRow("Response", sig.latencyMs?.let { "$it ms" } ?: "--")
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("TRANSPONDERS", style = Nx.t(11, FontWeight.Black, Nx.Dim))
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (i in 0 until sig.transponderCount.coerceAtMost(8)) {
                val focused = i == st.signalIndex
                val active = i + 1 == sig.transponder
                Box(
                    Modifier.size(92.dp, 40.dp).scaled(focusScale(focused, 1.08f))
                        .then(if (focused) Modifier.clay(Color(0xFF3E4660), 12.dp, lifted = true) else Modifier.neu(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (active) Nx.Green else Color(0xFF3A3F4E)))
                        Spacer(Modifier.width(6.dp))
                        Text("TP ${i + 1}", style = Nx.t(12, FontWeight.Bold, if (focused) Color.White else Nx.Dim, mono = true))
                    }
                }
            }
            if (sig.transponderCount == 0) Text("No transponder", style = Nx.t(12, color = Nx.Faint))
        }
        Spacer(Modifier.weight(1f))
        KeyHints(null to "◀▶ Select transponder", null to "OK Switch", null to "BACK Close")
    }
}

@Composable
private fun LcdLine(text: String) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFF0E1A0E))
            .border(2.dp, Brush.verticalGradient(listOf(Color(0xFF15181F), Color(0xFF9CA3B2))), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(text, style = Nx.t(12, FontWeight.Bold, Color(0xFF7CFF9A), mono = true), maxLines = 1)
    }
}

@Composable
private fun InfoRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(k, style = Nx.t(11, FontWeight.SemiBold, Color(0xFF2A2E39)), modifier = Modifier.weight(1f))
        Text(v, style = Nx.t(11, FontWeight.Black, Color(0xFF101218), mono = true))
    }
}

/** Analogue needle gauge with a chrome rim. */
@Composable
private fun Gauge(label: String, value: Float, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val v by animateFloatAsState(value, tween(if (reduced) 0 else 900), label = "gauge")
    Column(modifier.height(170.dp).metal(14.dp).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = Nx.t(11, FontWeight.Black, Color(0xFF14161C)))
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val cx = size.width / 2
            val cy = size.height * 0.92f
            val r = minOf(size.width / 2, size.height) * 0.86f
            drawCircle(Brush.radialGradient(listOf(Color(0xFF1C2030), Color(0xFF090B11)), center = Offset(cx, cy), radius = r), r, Offset(cx, cy))
            drawArc(
                Brush.sweepGradient(listOf(Nx.Red, Nx.Yellow, Nx.Green, Nx.Red), center = Offset(cx, cy)),
                180f, 180f, false, topLeft = Offset(cx - r * 0.82f, cy - r * 0.82f), size = androidx.compose.ui.geometry.Size(r * 1.64f, r * 1.64f),
                style = Stroke(r * 0.1f, cap = StrokeCap.Round),
            )
            for (k in 0..10) {
                val a = Math.toRadians(180.0 + k * 18.0)
                val o = Offset(cx + (r * 0.95f * cos(a)).toFloat(), cy + (r * 0.95f * sin(a)).toFloat())
                val i = Offset(cx + (r * (if (k % 5 == 0) 0.70f else 0.80f) * cos(a)).toFloat(), cy + (r * (if (k % 5 == 0) 0.70f else 0.80f) * sin(a)).toFloat())
                drawLine(Color.White.copy(alpha = 0.7f), i, o, 2f)
            }
            val a = Math.toRadians(180.0 + 180.0 * v)
            val tip = Offset(cx + (r * 0.78f * cos(a)).toFloat(), cy + (r * 0.78f * sin(a)).toFloat())
            drawLine(Color(0xFFFF3B3B), Offset(cx, cy), tip, 4f, cap = StrokeCap.Round)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFE8ECF5), Color(0xFF5A6070))), r * 0.09f, Offset(cx, cy))
        }
        Text("${(v * 100).toInt()}%", style = Nx.t(16, FontWeight.Black, Color(0xFF101218), mono = true))
    }
}
