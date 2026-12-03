package com.dynamicai.launcher.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.data.WeatherState
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin

/*
 * Віджети в стилі «живого скла»: криві й рідини замість сухих смужок.
 * Малювання — лише у фазі draw (Canvas читає стан анімації), тож перекомпозицій на кадр немає.
 */

/**
 * Прогноз погоди кривою: плавна лінія максимумів із градієнтною заливкою.
 * Ведення пальцем по графіку показує день і температуру (як «скраб» у Daylight).
 */
@Composable
internal fun WeatherCurveCard(w: WeatherState.Data, accent: Color) {
    val days = w.forecast.take(7)
    var scrub by remember { mutableStateOf<Float?>(null) }   // 0..1 по ширині або null
    val idx = scrub?.let { ((it * (days.size - 1)) + 0.5f).toInt().coerceIn(0, days.lastIndex) }
    val shown = idx?.let { days[it] }
    // Плавне ковзання позначки до найближчого дня
    val marker by animateFloatAsState(
        targetValue = idx?.let { it / (days.size - 1f).coerceAtLeast(1f) } ?: 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f), label = "wMarker"
    )
    val markerAlpha by animateFloatAsState(if (idx != null) 1f else 0f, tween(180), label = "wMarkerA")

    val sky = remember(w.icon) { skyColors(w.icon) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(sky.first.copy(alpha = 0.55f), sky.second.copy(alpha = 0.18f))))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(shown?.icon ?: w.icon, fontSize = 24.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (shown != null) "${shown.dayName} · ${shown.tempMax}° / ${shown.tempMin}°" else "${w.tempC}° · ${w.description}",
                    color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
                Text(
                    if (shown != null) "веди пальцем, щоб гортати дні" else "${w.tempMin}°…${w.tempMax}° · відчувається ${w.feelsLike}°",
                    color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, maxLines = 1
                )
            }
            Text("${shown?.tempMax ?: w.tempC}°", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
        }
        if (days.size >= 2) {
            Spacer(Modifier.height(6.dp))
            val maxT = days.maxOf { it.tempMax }; val minT = days.minOf { it.tempMin }
            val range = (maxT - minT).coerceAtLeast(1).toFloat()
            Canvas(
                Modifier.fillMaxWidth().height(54.dp).pointerInput(days.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        scrub = (down.position.x / size.width).coerceIn(0f, 1f)
                        do {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            scrub = (ch.position.x / size.width).coerceIn(0f, 1f)
                            ch.consume()
                        } while (ch.pressed)
                        scrub = null
                    }
                }
            ) {
                val pad = 6.dp.toPx()
                val h = size.height - pad * 2
                val step = size.width / (days.size - 1)
                fun y(t: Int) = pad + h * (1f - (t - minT) / range)
                val pts = days.mapIndexed { i, d -> Offset(i * step, y(d.tempMax)) }
                val lows = days.mapIndexed { i, d -> Offset(i * step, y(d.tempMin)) }
                val line = smoothPath(pts)
                // Заливка між кривою максимумів і низом
                val fill = Path().apply {
                    addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent)))
                drawPath(smoothPath(lows), Color.White.copy(alpha = 0.25f), style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
                drawPath(line, Color.White.copy(alpha = 0.9f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                // Позначка скрабу
                if (markerAlpha > 0.01f) {
                    val mx = marker * size.width
                    val my = sampleY(pts, mx)
                    drawLine(Color.White.copy(alpha = 0.3f * markerAlpha), Offset(mx, 0f), Offset(mx, size.height), 1.dp.toPx())
                    drawCircle(accent.copy(alpha = markerAlpha), 5.dp.toPx(), Offset(mx, my))
                    drawCircle(Color.White.copy(alpha = markerAlpha), 2.5.dp.toPx(), Offset(mx, my))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                days.forEachIndexed { i, d ->
                    Text(
                        d.dayName.take(2), fontSize = 10.sp,
                        color = if (i == idx) Color.White else Color.White.copy(alpha = 0.55f),
                        fontWeight = if (i == idx) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

/** Гладка крива через точки (кубічні сегменти з горизонтальними дотичними — без «перельотів»). */
private fun smoothPath(p: List<Offset>): Path = Path().apply {
    if (p.isEmpty()) return@apply
    moveTo(p[0].x, p[0].y)
    for (i in 1 until p.size) {
        val a = p[i - 1]; val b = p[i]; val mx = (a.x + b.x) / 2f
        cubicTo(mx, a.y, mx, b.y, b.x, b.y)
    }
}

/** Y на кривій для довільного X (та сама інтерполяція, що й smoothPath). */
private fun sampleY(p: List<Offset>, x: Float): Float {
    if (p.size < 2) return p.firstOrNull()?.y ?: 0f
    val i = p.indexOfLast { it.x <= x }.coerceIn(0, p.size - 2)
    val a = p[i]; val b = p[i + 1]
    val t = ((x - a.x) / (b.x - a.x)).coerceIn(0f, 1f)
    // Безьє з контрольними точками (mx, a.y) і (mx, b.y): x майже лінійний, y — smoothstep
    val s = t * t * (3 - 2 * t)
    return a.y + (b.y - a.y) * s
}

private fun skyColors(icon: String): Pair<Color, Color> = when {
    icon.contains("☀") -> Color(0xFFFFB347) to Color(0xFF4A90E2)
    icon.contains("🌧") || icon.contains("🌦") || icon.contains("⛈") -> Color(0xFF3A4A6B) to Color(0xFF1C2333)
    icon.contains("❄") || icon.contains("🌨") -> Color(0xFF9FC5E8) to Color(0xFF3D5A80)
    icon.contains("🌙") -> Color(0xFF2C3E73) to Color(0xFF0E1330)
    else -> Color(0xFF5B7DB1) to Color(0xFF2A3550)
}

/**
 * Заряд рідиною: хвиля на поверхні, а під час зарядки — бульбашки, що піднімаються.
 * Анімаційний цикл працює лише під час зарядки (інакше статичний кадр).
 */
@Composable
internal fun LiquidBatteryCard(pct: Int, charging: Boolean, accent: Color, danger: Color, ok: Color) {
    val level by animateFloatAsState(pct.coerceIn(0, 100) / 100f, tween(900), label = "liqLevel")
    val time by produceState(0f, charging) {
        if (!charging) return@produceState
        val start = withFrameMillis { it }
        while (isActive) { value = (withFrameMillis { it } - start) / 1000f }
    }
    val color = when { pct <= 15 -> danger; charging -> ok; else -> accent }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("$pct%", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light)
            Text(if (charging) "⚡ Заряджається" else "Акумулятор", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
        }
        Canvas(Modifier.width(96.dp).height(40.dp)) {
            val r = CornerRadius(10.dp.toPx())
            val capW = 4.dp.toPx()
            val body = Size(size.width - capW - 2.dp.toPx(), size.height)
            drawRoundRect(Color.White.copy(alpha = 0.10f), size = body, cornerRadius = r)
            drawRoundRect(Color.White.copy(alpha = 0.25f), topLeft = Offset(body.width + 2.dp.toPx(), size.height * 0.3f),
                size = Size(capW, size.height * 0.4f), cornerRadius = CornerRadius(2.dp.toPx()))
            val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, body.width, body.height, r)) }
            clipPath(clip) {
                // Рідина заповнює зліва направо; правий край — вертикальна хвиля
                val edge = body.width * level
                val amp = if (charging) 3.dp.toPx() else 1.dp.toPx()
                val liquid = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(edge, 0f)
                    val steps = 16
                    for (s in 0..steps) {
                        val yy = body.height * s / steps
                        val xx = edge + amp * sin((yy / body.height * 2f * PI + time * 4f).toFloat())
                        lineTo(xx, yy)
                    }
                    lineTo(0f, body.height); close()
                }
                drawPath(liquid, Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color), endX = edge.coerceAtLeast(1f)))
                if (charging && edge > 8f) {
                    // Бульбашки: детерміновані траєкторії, тож не потрібен стан
                    for (b in 0 until 7) {
                        val seed = b * 0.37f
                        val period = 1.6f + (b % 3) * 0.5f
                        val ph = ((time / period) + seed) % 1f
                        val bx = edge * ((b * 0.61f + 0.13f) % 1f) * 0.95f
                        val by = body.height * (1f - ph)
                        val br = (1.2f + (b % 3)) * density * (0.6f + 0.4f * ph)
                        drawCircle(Color.White.copy(alpha = 0.55f * (1f - ph)), br, Offset(bx + 2f * sin(ph * 6f + b), by))
                    }
                }
                // Скляний відблиск зверху
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), endY = body.height * 0.5f),
                    size = Size(body.width, body.height * 0.5f))
            }
        }
    }
}
