package com.nexustv.player.tv.ui

import android.graphics.Paint
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexustv.player.tv.UiStyle
import kotlin.math.cos
import kotlin.math.sin

/** Palette of the NEXUS receiver UI. */
object Nx {
    val Space = Color(0xFF04060D)
    val Deep = Color(0xFF0A0F1F)
    val Panel = Color(0xFF111832)
    val Cyan = Color(0xFF3EE6FF)
    val Violet = Color(0xFF8B5CFF)
    val Magenta = Color(0xFFFF4FD8)
    val Gold = Color(0xFFFFC860)
    val Green = Color(0xFF3DFFA8)
    val Red = Color(0xFFFF4D6A)
    val Yellow = Color(0xFFFFD84D)
    val Blue = Color(0xFF4D8BFF)
    val Text = Color(0xFFF4F7FF)
    val Dim = Color(0xFFA9B3D1)
    val Faint = Color(0xFF65708F)
    val Accent = Brush.linearGradient(listOf(Cyan, Violet, Magenta))
    val AccentH = Brush.horizontalGradient(listOf(Cyan, Violet, Magenta))

    // Neumorphic base and its two shadows.
    val NeuBase = Color(0xFF161C2E)
    val NeuDark = Color(0xFF070A12)
    val NeuLight = Color(0xFF26304C)

    val Mono = FontFamily.Monospace

    fun t(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Text, mono: Boolean = false) =
        TextStyle(fontSize = size.sp, fontWeight = weight, color = color, fontFamily = if (mono) Mono else FontFamily.SansSerif)
}

/** Motion is reduced app-wide when the viewer asks for it (also helps slow boxes). */
val LocalReducedMotion = compositionLocalOf { false }
val LocalUiStyle = compositionLocalOf { UiStyle.LIQUID_GLASS }

private val nativePaint = Paint(Paint.ANTI_ALIAS_FLAG)

private fun DrawScope.shadowRoundRect(color: Color, radius: Float, blur: Float, dx: Float, dy: Float, corner: Float, fill: Color) {
    drawIntoCanvas { c ->
        nativePaint.color = fill.toArgb()
        nativePaint.setShadowLayer(blur, dx, dy, color.toArgb())
        c.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner, corner, nativePaint)
        nativePaint.clearShadowLayer()
    }
}

/** Frosted glass: translucent fill, bright rim on the lit edge. */
fun Modifier.glass(shape: Shape, tint: Color = Color.White, strength: Float = 1f): Modifier = this
    .background(Color(0xCC0B1124), shape)
    .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.16f * strength), tint.copy(alpha = 0.04f * strength))), shape)
    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.18f))), shape)

/** Liquid glass: glass plus a slow travelling specular highlight and a refraction rim. */
fun Modifier.liquidGlass(shape: Shape, sheen: State<Float>?): Modifier = this
    .background(Brush.linearGradient(listOf(Color(0xD9101A36), Color(0xC0070B18), Color(0xD9141030))), shape)
    .border(1.2.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Nx.Cyan.copy(alpha = 0.10f), Color.White.copy(alpha = 0.08f), Nx.Magenta.copy(alpha = 0.35f))), shape)
    .drawWithContent {
        drawContent()
        val p = sheen?.value ?: 0.3f
        val x = -size.width * 0.6f + p * size.width * 2.2f
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), Color.Transparent),
                start = Offset(x, 0f), end = Offset(x + size.width * 0.35f, size.height),
            ),
        )
        // top inner highlight like the meniscus of a drop
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), endY = size.height * 0.35f))
    }

/** Soft extruded surface. */
fun Modifier.neu(corner: Dp = 18.dp, pressed: Boolean = false): Modifier = this.drawBehind {
    val r = corner.toPx()
    val d = if (pressed) 3.dp.toPx() else 6.dp.toPx()
    shadowRoundRect(Nx.NeuDark, r, d * 2.2f, d, d, r, Nx.NeuBase)
    shadowRoundRect(Nx.NeuLight.copy(alpha = 0.9f), r, d * 2.2f, -d, -d, r, Nx.NeuBase)
    if (pressed) {
        drawRoundRectBrush(Brush.linearGradient(listOf(Nx.NeuDark.copy(alpha = 0.7f), Nx.NeuLight.copy(alpha = 0.3f))), r)
    } else {
        drawRoundRectBrush(Brush.linearGradient(listOf(Color(0xFF1C2338), Color(0xFF121727))), r)
    }
}

/** Puffy clay tile with an inner highlight and a coloured soft drop shadow. */
fun Modifier.clay(color: Color, corner: Dp = 26.dp, lifted: Boolean = false): Modifier = this.drawBehind {
    val r = corner.toPx()
    shadowRoundRect(color.copy(alpha = if (lifted) 0.65f else 0.35f), r, (if (lifted) 26 else 14).dp.toPx(), 0f, (if (lifted) 12 else 6).dp.toPx(), r, color)
    drawRoundRectBrush(Brush.linearGradient(listOf(lighten(color, 0.25f), color, darken(color, 0.25f)), start = Offset.Zero, end = Offset(size.width, size.height)), r)
    drawRoundRectBrush(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), center = Offset(size.width * 0.28f, size.height * 0.22f), radius = size.minDimension * 0.75f), r)
    drawRoundRectBrush(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)), startY = size.height * 0.55f), r)
}

/** Brushed metal with a bevel, for the receiver-style signal panel. */
fun Modifier.metal(corner: Dp = 10.dp): Modifier = this.drawBehind {
    val r = corner.toPx()
    drawRoundRectBrush(
        Brush.linearGradient(
            listOf(Color(0xFF3A3F4B), Color(0xFF8A919F), Color(0xFF4A505D), Color(0xFFB3BAC6), Color(0xFF3B404C), Color(0xFF6E7582)),
            start = Offset.Zero, end = Offset(size.width, size.height * 0.4f),
        ), r,
    )
    var y = 0f
    while (y < size.height) {
        drawLine(Color.White.copy(alpha = 0.035f), Offset(0f, y), Offset(size.width, y), 1f)
        y += 3f
    }
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Black.copy(alpha = 0.6f))), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = Stroke(2.dp.toPx()))
}

private fun DrawScope.drawRoundRectBrush(brush: Brush, r: Float) =
    drawRoundRect(brush, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))

fun lighten(c: Color, f: Float) = Color(c.red + (1 - c.red) * f, c.green + (1 - c.green) * f, c.blue + (1 - c.blue) * f, c.alpha)
fun darken(c: Color, f: Float) = Color(c.red * (1 - f), c.green * (1 - f), c.blue * (1 - f), c.alpha)

/** Surface for panels that follows the viewer's chosen display style. */
@Composable
fun Modifier.styledPanel(shape: Shape = RoundedCornerShape(22.dp)): Modifier {
    val style = LocalUiStyle.current
    val sheen = rememberSheen()
    return when (style) {
        UiStyle.LIQUID_GLASS -> liquidGlass(shape, sheen)
        UiStyle.GLASS, UiStyle.AURORA -> glass(shape)
        UiStyle.NEUMORPHIC -> neu(22.dp)
        UiStyle.CLAY -> clay(Color(0xFF1E2550), 28.dp)
        UiStyle.SKEUO -> this.background(Brush.verticalGradient(listOf(Color(0xF2232733), Color(0xF20E1016))), shape)
            .border(1.5.dp, Brush.verticalGradient(listOf(Color(0xFF9AA3B5), Color(0xFF20242E))), shape)
    }
}

@Composable
fun rememberSheen(): State<Float>? {
    if (LocalReducedMotion.current) return null
    val t = rememberInfiniteTransition(label = "sheen")
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart), label = "sheenP")
}

/** Focus "lift": scale and glow, the same everywhere so remote navigation feels consistent. */
@Composable
fun focusScale(focused: Boolean, to: Float = 1.06f): Float {
    val reduced = LocalReducedMotion.current
    val s by animateFloatAsState(if (focused) to else 1f, tween(if (reduced) 0 else 180, easing = FastOutSlowInEasing), label = "fs")
    return s
}

fun Modifier.focusRing(focused: Boolean, shape: Shape, width: Dp = 2.dp): Modifier =
    if (focused) this.border(width, Nx.AccentH, shape) else this

fun Modifier.scaled(s: Float): Modifier = this.graphicsLayer { scaleX = s; scaleY = s }

/** Animated aurora light-field background. Pure canvas gradients, cheap on TV GPUs. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, intensity: Float = 1f) {
    val reduced = LocalReducedMotion.current
    val phase = if (reduced) remember { mutableFloatStateOf(0.2f) } else {
        val t = rememberInfiniteTransition(label = "aurora")
        t.animateFloat(0f, (Math.PI * 2).toFloat(), infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "auroraP")
    }
    Box(modifier.fillMaxSize().background(Nx.Space)) {
        Canvas(Modifier.fillMaxSize()) {
            val p = phase.value
            val w = size.width
            val h = size.height
            fun blob(c: Color, cx: Float, cy: Float, r: Float) =
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = c.alpha * intensity), Color.Transparent), center = Offset(cx, cy), radius = r), radius = r, center = Offset(cx, cy))
            blob(Nx.Violet.copy(alpha = 0.55f), w * (0.25f + 0.12f * sin(p)), h * (0.30f + 0.10f * cos(p * 1.3f)), w * 0.45f)
            blob(Nx.Cyan.copy(alpha = 0.35f), w * (0.75f + 0.10f * cos(p)), h * (0.25f + 0.12f * sin(p * 0.8f)), w * 0.40f)
            blob(Nx.Magenta.copy(alpha = 0.30f), w * (0.55f + 0.15f * sin(p * 0.7f)), h * (0.85f + 0.08f * cos(p)), w * 0.50f)
            blob(Color(0xFF1B3BFF).copy(alpha = 0.30f), w * (0.10f + 0.08f * cos(p * 1.1f)), h * (0.90f), w * 0.35f)
            // aurora curtains
            rotate(-12f) {
                for (i in 0 until 3) {
                    val y = h * (0.18f + i * 0.12f) + sin(p + i) * h * 0.04f
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Transparent, listOf(Nx.Green, Nx.Cyan, Nx.Violet)[i].copy(alpha = 0.10f * intensity), Color.Transparent), startY = y - h * 0.08f, endY = y + h * 0.08f),
                        topLeft = Offset(-w * 0.2f, y - h * 0.08f), size = androidx.compose.ui.geometry.Size(w * 1.4f, h * 0.16f),
                    )
                }
            }
        }
    }
}
