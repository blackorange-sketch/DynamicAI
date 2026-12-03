package com.dynamicai.launcher.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.hypot
import kotlin.math.sin

/*
 * «Рідкі» краплі, що відокремлюються від острова (за мотивами Edge):
 * між островом і краплею тягнеться перешийок, який тоншає й рветься, коли крапля відходить.
 */

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

// Непрозоре «чорнило» + прозорість шару цілком: перешийок і крапля зливаються без темних швів
private val DropInk = Color(0xFF07070B)
private const val DROP_ALPHA = 0.86f

/**
 * Перешийок між двома дотичними краями: [a] і [b] — центри країв, [wA]/[wB] — їхня ширина,
 * [pinch] 0 — товстий міст, 1 — порвався (не малюється).
 */
internal fun DrawScope.gooNeck(a: Offset, b: Offset, wA: Float, wB: Float, pinch: Float, color: Color) {
    if (pinch >= 0.999f) return
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = hypot(dx, dy).coerceAtLeast(0.001f)
    val nx = -dy / len; val ny = dx / len               // перпендикуляр
    val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    val waist = minOf(wA, wB) / 2f * (1f - pinch) * (1f - pinch)
    val p = Path().apply {
        moveTo(a.x + nx * wA / 2f, a.y + ny * wA / 2f)
        quadraticBezierTo(mid.x + nx * waist, mid.y + ny * waist, b.x + nx * wB / 2f, b.y + ny * wB / 2f)
        lineTo(b.x - nx * wB / 2f, b.y - ny * wB / 2f)
        quadraticBezierTo(mid.x - nx * waist, mid.y - ny * waist, a.x - nx * wA / 2f, a.y - ny * wA / 2f)
        close()
    }
    drawPath(p, color)
}

/**
 * Голосова крапля: коли помічник слухає, з-під острова «витікає» крапля,
 * відривається і розтягується в смужку запису з живою хвилею голосу та розпізнаним текстом.
 * Дотик — зупинити запис. Розміщується одразу під капсулою (верх = низ острова).
 */
@Composable
internal fun VoiceDrop(
    listening: Boolean,
    micLevel: () -> Float,
    heard: () -> String,
    width: Dp,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val g = remember { Animatable(0f) }
    LaunchedEffect(listening) {
        if (listening) g.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 200f))
        else g.animateTo(0f, spring(dampingRatio = 1f, stiffness = 420f))
    }
    val present by remember { derivedStateOf { g.value > 0.005f } }
    if (!present && !listening) return

    // Історія гучності для хвилі (оновлюється ~16 разів на секунду лише під час запису)
    val hist = remember { FloatArray(26) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(listening) {
        while (listening && isActive) {
            System.arraycopy(hist, 1, hist, 0, hist.size - 1)
            hist[hist.size - 1] = micLevel()
            tick++
            delay(60)
        }
    }
    val text = heard()
    val measurer = rememberTextMeasurer()
    val style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)

    val dropH = 46.dp
    val gap = 10.dp
    Box(modifier.size(width, gap + dropH + 6.dp)) {
        Canvas(Modifier.matchParentSize().clipToBounds().graphicsLayer { alpha = DROP_ALPHA }) {
            @Suppress("UNUSED_EXPRESSION") tick
            val gv = g.value
            val dh = dropH.toPx(); val gp = gap.toPx()
            val top = lerp(-dh, gp, gv)                                    // верх краплі відносно низу острова
            val stretch = ((gv - 0.5f) / 0.5f).coerceIn(0f, 1.2f)
            val w = lerp(30.dp.toPx(), size.width, stretch.coerceAtMost(1f)) + (stretch - 1f).coerceAtLeast(0f) * 40f
            val cx = size.width / 2f
            if (top > -2f && top < gp) {
                gooNeck(Offset(cx, -2f), Offset(cx, top + 2f), 36.dp.toPx(), minOf(w, 36.dp.toPx()), (top / gp).coerceIn(0f, 1f), DropInk)
            }
            drawRoundRect(DropInk, Offset(cx - w / 2f, top), Size(w, dh), CornerRadius(dh / 2f))

            val a = ((stretch - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (a > 0.01f) {
                val left = cx - w / 2f
                val cy = top + dh / 2f
                // Пульсуюча червона крапка
                val pulse = 0.7f + 0.3f * sin(tick * 0.35f)
                drawCircle(Color(0xFFFF453A).copy(alpha = a * pulse), 4.dp.toPx(), Offset(left + 18.dp.toPx(), cy))
                // Кнопка «стоп» праворуч
                val sx = left + w - 23.dp.toPx()
                drawCircle(Color.White.copy(alpha = a), 14.dp.toPx(), Offset(sx, cy))
                val sq = 9.dp.toPx()
                drawRoundRect(DropInk, Offset(sx - sq / 2f, cy - sq / 2f), Size(sq, sq), CornerRadius(2.dp.toPx()))
                // Текст (якщо вже щось розпізнано) і хвиля під ним
                val x0 = left + 32.dp.toPx(); val x1 = sx - 22.dp.toPx()
                val hasText = text.isNotBlank()
                if (hasText && x1 > x0) {
                    val layout = measurer.measure(
                        text.takeLast(80), style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = (x1 - x0).toInt())
                    )
                    drawText(layout, topLeft = Offset(x0, top + 7.dp.toPx()), alpha = a)
                }
                val waveCy = if (hasText) top + dh - 13.dp.toPx() else cy
                val waveH = if (hasText) 12.dp.toPx() else 22.dp.toPx()
                val n = hist.size
                val step = (x1 - x0) / n
                if (step > 1f) for (i in 0 until n) {
                    val bh = (waveH * (0.15f + 0.85f * hist[i])).coerceAtLeast(2.dp.toPx())
                    val bw = step * 0.5f
                    drawRoundRect(
                        Color.White.copy(alpha = a * (0.45f + 0.55f * i / n)),
                        Offset(x0 + i * step, waveCy - bh / 2f), Size(bw, bh), CornerRadius(bw / 2f)
                    )
                }
            }
        }
        // Дотик по краплі — зупинити запис
        Box(
            Modifier.padding(top = gap).fillMaxWidth().height(dropH)
                .pointerInput(listening) { if (listening) detectTapGestures { onStop() } }
        )
    }
}

/**
 * Лічильник сповіщень окремою краплею праворуч від острова: при новому сповіщенні
 * вона «відкрапує» з капсули (перешийок тягнеться і рветься) і лишається поруч.
 * Канва починається від правого краю капсули.
 */
@Composable
internal fun BadgeDrop(count: Int, visible: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val b = remember { Animatable(0f) }
    var last by remember { mutableIntStateOf(0) }
    LaunchedEffect(count, visible) {
        val show = visible && count > 0
        if (!show) { b.animateTo(0f, spring(dampingRatio = 1f, stiffness = 500f)); last = count; return@LaunchedEffect }
        if (count > last || b.value < 0.01f) {
            // Нове сповіщення — крапля заново витікає з острова
            b.snapTo(0f)
            b.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 260f))
        }
        last = count
    }
    val present by remember { derivedStateOf { b.value > 0.005f } }
    if (!present) return
    val measurer = rememberTextMeasurer()
    val label = if (count > 9) "9+" else "$count"
    val style = TextStyle(color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    Canvas(modifier.size(34.dp, ISLAND_H).graphicsLayer { alpha = DROP_ALPHA }) {
        val bv = b.value
        val r = 9.dp.toPx()
        val cy = size.height / 2f
        val cx = lerp(-r - 4.dp.toPx(), 6.dp.toPx() + r, bv)   // з-під капсули назовні
        val edge = cx - r
        if (edge > -r && edge < 6.dp.toPx()) {
            gooNeck(Offset(-4.dp.toPx(), cy), Offset(edge + 1f, cy), 16.dp.toPx(), 12.dp.toPx(),
                (edge / 6.dp.toPx()).coerceIn(0f, 1f), DropInk)
        }
        // Поки крапля під капсулою — не малюємо її поверх острова
        clipRect(left = 0f) {
            drawCircle(DropInk, r + 1.5.dp.toPx(), Offset(cx, cy))
            drawCircle(accent, r, Offset(cx, cy))
            val a = ((bv - 0.4f) / 0.6f).coerceIn(0f, 1f)
            if (a > 0f) {
                val l = measurer.measure(label, style)
                drawText(l, topLeft = Offset(cx - l.size.width / 2f, cy - l.size.height / 2f), alpha = a)
            }
        }
    }
}
