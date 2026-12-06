package com.ercris.animemusic

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Paleta compartida por todas las pantallas
internal val Bg = Color(0xFF070B1D)
internal val Panel = Color(0xFF0D1430)
internal val PanelLight = Color(0xFF162050)
internal val Cyan = Color(0xFF35DFFF)
internal val Violet = Color(0xFF8B5CF6)
internal val Pink = Color(0xFFFF6FD8)
internal val Muted = Color(0xFFAAB4D2)
internal val Mint = Color(0xFF3DF2B0)

/** Cielo nocturno: degradado, luna con brillo, pétalos y un torii tenue. */
@Composable
internal fun SkyBackground(
    modifier: Modifier = Modifier,
    showTorii: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF080E3A), Color(0xFF16125A), Color(0xFF2B1672))))
            .drawBehind {
                val w = size.width
                val h = size.height
                val moon = Offset(w * 0.84f, h * 0.13f)

                // Luna: brillo suave y disco apagado para que no compita con los textos
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0x33B9C8FF), Color.Transparent),
                        center = moon, radius = w * 0.55f
                    ),
                    radius = w * 0.55f, center = moon
                )
                drawCircle(Color(0xFFC9D6FF).copy(alpha = 0.22f), radius = w * 0.12f, center = moon)
                drawCircle(Color(0xFF9FB0E8).copy(alpha = 0.12f), radius = w * 0.025f, center = moon + Offset(-w * 0.03f, w * 0.02f))

                // Torii muy tenue, solo en la pantalla de inicio y en el borde derecho
                if (showTorii) {
                    val toriiColor = Color(0xFF6B2D7F).copy(alpha = 0.16f)
                    val tx = w * 0.88f
                    val ty = h * 0.60f
                    val tw = w * 0.22f
                    drawRect(toriiColor, Offset(tx - tw / 2, ty), Size(tw, h * 0.010f))
                    drawRect(toriiColor, Offset(tx - tw * 0.42f, ty + h * 0.025f), Size(tw * 0.84f, h * 0.006f))
                    drawRect(toriiColor, Offset(tx - tw * 0.36f, ty), Size(w * 0.012f, h * 0.10f))
                    drawRect(toriiColor, Offset(tx + tw * 0.36f - w * 0.012f, ty), Size(w * 0.012f, h * 0.10f))
                }

                // Pétalos de sakura, en los bordes para no cruzar el texto
                val petals = listOf(
                    0.04f to 0.30f, 0.96f to 0.45f, 0.03f to 0.58f, 0.95f to 0.66f,
                    0.05f to 0.80f, 0.93f to 0.88f, 0.50f to 0.97f, 0.08f to 0.12f
                )
                petals.forEachIndexed { i, (fx, fy) ->
                    val r = (2.5f + (i % 3) * 1.4f).dp.toPx()
                    drawCircle(Pink.copy(alpha = 0.22f), radius = r, center = Offset(w * fx, h * fy))
                }
            },
        content = content
    )
}

/** Barras de ecualizador animadas, de cian a violeta. */
@Composable
internal fun EqualizerBars(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    Canvas(modifier) {
        val n = 34
        val gap = 4.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val a = abs(sin(phase + i * 0.47f))
            val shape = 0.45f + 0.55f * abs(cos(i * 0.33f))
            val bh = size.height * (0.14f + 0.86f * a * shape)
            val color = lerp(Cyan, Violet, i / (n - 1f)).copy(alpha = 0.85f)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (bw + gap), size.height - bh),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }
    }
}

/** Micrófono dibujado a mano (no hay icono de micrófono en el paquete básico). */
@Composable
internal fun MicIcon(modifier: Modifier = Modifier, color: Color = Color.White) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.075f
        val bodyW = w * 0.34f
        drawRoundRect(
            color = color,
            topLeft = Offset((w - bodyW) / 2, h * 0.02f),
            size = Size(bodyW, h * 0.5f),
            cornerRadius = CornerRadius(bodyW / 2)
        )
        drawArc(
            color = color, startAngle = 0f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(w * 0.2f, h * 0.2f), size = Size(w * 0.6f, h * 0.5f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawLine(color, Offset(w / 2, h * 0.7f), Offset(w / 2, h * 0.9f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.93f), Offset(w * 0.66f, h * 0.93f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

/** Televisor dibujado a mano para representar el animé. */
@Composable
internal fun TvIcon(modifier: Modifier = Modifier, color: Color = Mint) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.08f
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.06f, h * 0.24f),
            size = Size(w * 0.88f, h * 0.68f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = Stroke(width = stroke)
        )
        drawLine(color, Offset(w * 0.5f, h * 0.24f), Offset(w * 0.3f, h * 0.06f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.5f, h * 0.24f), Offset(w * 0.7f, h * 0.06f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
