package com.nexustv.player.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nexustv.player.lineup.TvChannel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue

@Composable
fun rememberNow(periodMs: Long = 1_000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(periodMs - now % periodMs)
        }
    }
    return now
}

fun timeText(t: Long, h24: Boolean): String =
    SimpleDateFormat(if (h24) "HH:mm" else "h:mm a", Locale.ENGLISH).format(Date(t))

fun dateText(t: Long): String = SimpleDateFormat("EEE, d MMM", Locale.ENGLISH).format(Date(t))

private val monoColors = listOf(Nx.Violet, Nx.Cyan, Nx.Magenta, Color(0xFF00C2A8), Color(0xFFFF8A3D), Nx.Blue)

/** Channel logo on a soft light plate (most broadcaster logos are made for light backgrounds). */
@Composable
fun ChannelLogo(ch: TvChannel?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    val shape = RoundedCornerShape(corner)
    val name = ch?.name.orEmpty()
    val c = monoColors[(name.hashCode().absoluteValue) % monoColors.size]
    var failed by remember(ch?.logo) { mutableStateOf(ch?.logo == null) }
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (failed) Brush.linearGradient(listOf(lighten(c, 0.1f), darken(c, 0.45f))) else Brush.verticalGradient(listOf(Color(0xFFF7F8FC), Color(0xFFD9DEEA))))
            .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text(monogram(name), style = Nx.t((size.value * 0.34f).toInt().coerceAtLeast(8), FontWeight.Black))
        } else {
            AsyncImage(
                model = ch?.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().padding(size * 0.12f),
            )
        }
    }
}

fun monogram(name: String): String {
    val words = name.split(' ', '-').filter { it.isNotBlank() && it.first().isLetterOrDigit() }
    return when {
        words.isEmpty() -> "TV"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

@Composable
fun Badge(text: String, color: Color = Nx.Cyan, filled: Boolean = false) {
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (filled) color else color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(text, style = Nx.t(9, FontWeight.Bold, if (filled) Nx.Space else color))
    }
}

/** Coloured remote-key hints at the bottom of panels, like a DTH guide footer. */
@Composable
fun KeyHints(vararg hints: Pair<Color?, String>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { (c, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c != null) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(5.dp))
                }
                Text(label, style = Nx.t(10, FontWeight.Medium, Nx.Dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Channel number in the receiver's display style. */
@Composable
fun ChannelNumber(n: Int, size: Int = 22, color: Color = Nx.Gold) {
    Text(n.toString().padStart(3, '0'), style = Nx.t(size, FontWeight.Black, color, mono = true))
}
