package com.nexustv.player.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexustv.player.tv.ScanStage
import com.nexustv.player.tv.TvUiState
import com.nexustv.player.lineup.TvGenre

@Composable
fun BootScreen() {
    val reduced = LocalReducedMotion.current
    val intro = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    val t = rememberInfiniteTransition(label = "boot")
    val spin = t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "bootSpin")
    val dots = t.animateFloat(0f, 3.99f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "bootDots")
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(intensity = 0.9f)
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(150.dp).graphicsLayer { scaleX = 0.6f + 0.4f * intro.value; scaleY = scaleX; alpha = intro.value }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val s = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                    rotate(spin.value) { drawArc(Brush.sweepGradient(listOf(Nx.Cyan, Nx.Violet, Nx.Magenta, Nx.Cyan)), 0f, 300f, false, style = s) }
                    rotate(-spin.value * 1.6f) {
                        drawArc(Color.White.copy(alpha = 0.25f), 0f, 120f, false, topLeft = Offset(size.width * 0.15f, size.height * 0.15f), size = Size(size.width * 0.7f, size.height * 0.7f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                Box(Modifier.size(86.dp).clay(Nx.Violet, 43.dp, lifted = true), contentAlignment = Alignment.Center) {
                    Text("N", style = Nx.t(46, FontWeight.Black))
                }
            }
            Spacer(Modifier.height(26.dp))
            Text("NEXUS TV", style = Nx.t(38, FontWeight.Black).copy(brush = Nx.AccentH, letterSpacing = androidx.compose.ui.unit.TextUnit(6f, androidx.compose.ui.unit.TextUnitType.Sp)), modifier = Modifier.graphicsLayer { alpha = intro.value })
            Spacer(Modifier.height(10.dp))
            Text("Starting receiver" + ".".repeat(dots.value.toInt()), style = Nx.t(13, FontWeight.Medium, Nx.Dim))
        }
        Text("Digital Receiver", style = Nx.t(10, FontWeight.Bold, Nx.Faint), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp))
    }
}

@Composable
fun ScanScreen(st: TvUiState) {
    val sc = st.scan
    val t = rememberInfiniteTransition(label = "scan")
    val sweep = t.animateFloat(0f, 360f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "sweep")
    val freqPhase = t.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "freq")
    val running = sc.stage == ScanStage.DOWNLOADING || sc.stage == ScanStage.SCANNING || sc.stage == ScanStage.BUILDING
    val fraction = when (sc.stage) {
        ScanStage.DOWNLOADING -> if (sc.total > 0) 0.15f * sc.done / sc.total else 0.02f
        ScanStage.SCANNING -> 0.15f + if (sc.total > 0) 0.8f * sc.done / sc.total else 0f
        ScanStage.BUILDING -> 0.97f
        ScanStage.DONE -> 1f
        ScanStage.FAILED -> 0f
    }
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(intensity = 0.7f)
        Row(Modifier.fillMaxSize().padding(36.dp)) {
            // Dish + radar visual
            Box(Modifier.width(330.dp).fillMaxHeight().styledPanel(RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(250.dp)) {
                    val c = Offset(size.width / 2, size.height / 2)
                    val r = size.minDimension / 2
                    for (k in 1..4) drawCircle(Nx.Cyan.copy(alpha = 0.10f + k * 0.03f), r * k / 4f, c, style = Stroke(1.5f))
                    drawLine(Nx.Cyan.copy(alpha = 0.15f), Offset(c.x - r, c.y), Offset(c.x + r, c.y))
                    drawLine(Nx.Cyan.copy(alpha = 0.15f), Offset(c.x, c.y - r), Offset(c.x, c.y + r))
                    if (running) rotate(sweep.value, c) {
                        drawArc(Brush.sweepGradient(listOf(Color.Transparent, Nx.Green.copy(alpha = 0.0f), Nx.Green.copy(alpha = 0.45f)), center = c), 270f, 90f, true, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2))
                    }
                    // blips: one per 40 channels found
                    val blips = (sc.found / 40).coerceAtMost(14)
                    for (b in 0 until blips) {
                        val a = Math.toRadians((b * 137.5) % 360)
                        val d = r * (0.3f + (b % 5) * 0.13f)
                        drawCircle(Nx.Green, 4f, Offset(c.x + (d * Math.cos(a)).toFloat(), c.y + (d * Math.sin(a)).toFloat()))
                    }
                    // dish
                    drawArc(Brush.linearGradient(listOf(Color(0xFFDDE3F0), Color(0xFF7C869C))), 20f, 140f, false, topLeft = Offset(c.x - r * 0.42f, c.y - r * 0.15f), size = Size(r * 0.84f, r * 0.6f), style = Stroke(6f, cap = StrokeCap.Round))
                    drawLine(Color(0xFFB8C0D0), Offset(c.x, c.y + r * 0.42f), Offset(c.x, c.y + r * 0.75f), 5f)
                    drawCircle(Nx.Gold, 6f, Offset(c.x, c.y + r * 0.02f))
                }
            }
            Spacer(Modifier.width(26.dp))
            Column(Modifier.weight(1f).fillMaxHeight().styledPanel(RoundedCornerShape(28.dp)).padding(24.dp)) {
                Text("Channel Scan", style = Nx.t(26, FontWeight.Black))
                Text(
                    when (sc.stage) {
                        ScanStage.DOWNLOADING -> "Downloading service information…"
                        ScanStage.SCANNING -> "Scanning transponders for available channels…"
                        ScanStage.BUILDING -> "Building channel list…"
                        ScanStage.DONE -> "Scan complete"
                        ScanStage.FAILED -> "No channels found. Check your internet connection."
                    },
                    style = Nx.t(13, color = if (sc.stage == ScanStage.FAILED) Nx.Red else Nx.Dim),
                )
                Spacer(Modifier.height(18.dp))
                Meter(fraction, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row {
                    val freq = 10700 + ((fraction * 2050) + freqPhase.value * 7).toInt()
                    Text(if (running) "Freq  $freq MHz   Pol ${if ((freq / 7) % 2 == 0) "H" else "V"}   SR 27500" else " ", style = Nx.t(11, FontWeight.Bold, Nx.Cyan, mono = true), modifier = Modifier.weight(1f))
                    Text("${(fraction * 100).toInt()}%", style = Nx.t(12, FontWeight.Black, mono = true))
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(sc.found.toString(), style = Nx.t(48, FontWeight.Black).copy(brush = Nx.AccentH))
                    Spacer(Modifier.width(10.dp))
                    Text("channels found", style = Nx.t(14, FontWeight.SemiBold, Nx.Dim), modifier = Modifier.padding(bottom = 10.dp))
                }
                Spacer(Modifier.height(10.dp))
                val byGenre = st.channels.groupingBy { it.genre }.eachCount()
                val chips = TvGenre.entries.filter { (byGenre[it] ?: 0) > 0 }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { g ->
                                Row(Modifier.width(132.dp).neu(10.dp).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(g.short, style = Nx.t(10, FontWeight.SemiBold, Nx.Dim), modifier = Modifier.weight(1f), maxLines = 1)
                                    Text("${byGenre[g]}", style = Nx.t(11, FontWeight.Black, Nx.Gold, mono = true))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                KeyHints(
                    *when (sc.stage) {
                        ScanStage.DONE -> arrayOf<Pair<Color?, String>>(null to "OK Start watching")
                        ScanStage.FAILED -> arrayOf<Pair<Color?, String>>(null to "OK Scan again")
                        else -> arrayOf<Pair<Color?, String>>(null to "Please wait. This takes a few minutes the first time.")
                    },
                )
            }
        }
        if (st.panel == com.nexustv.player.tv.Panel.EXIT) Box(Modifier.fillMaxSize()) { ExitDialog(st) }
    }
}

@Suppress("unused")
private fun Modifier.fullW() = this.fillMaxWidth()
