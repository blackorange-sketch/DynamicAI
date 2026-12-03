package com.dynamicai.launcher.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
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

/** Ease-out із перельотом («back»): значення проскакує ціль і м'яко повертається — як крапля, що набирає форму. */
internal class BackOut(private val s: Float = 1.70158f) : androidx.compose.animation.core.Easing {
    override fun transform(fraction: Float): Float {
        val c1 = 1.70158f * s
        val c3 = c1 + 1f
        val t = fraction - 1f
        return 1f + c3 * t * t * t + c1 * t * t
    }
}

/** Поява елемента з невеликою затримкою: виринає знизу, трохи збільшуючись (каскад у панелі). */
internal fun Modifier.flowIn(delayMs: Int): Modifier = composed {
    val a = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(delayMs.toLong())
        a.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 320f))
    }
    graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * 14.dp.toPx()
        val sc = 0.96f + 0.04f * v
        scaleX = sc; scaleY = sc
    }
}

/**
 * Плеєр у стилі Lens: фон підфарбовується кольором обкладинки, зміна треку — «жалюзі»,
 * прогрес — хвиля зі смужок, яку можна вести пальцем (перемотування).
 */
@Composable
internal fun LensPlayerCard(np: com.dynamicai.launcher.music.NowPlaying) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val hub = com.dynamicai.launcher.music.MediaHub
    // Колір обкладинки (Palette — у фоні, раз на обкладинку)
    val tint by produceState(Color(0xFF3A3A40), np.art) {
        val a = np.art ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                val p = androidx.palette.graphics.Palette.from(a).maximumColorCount(12).generate()
                Color(p.getVibrantColor(p.getDominantColor(0xFF3A3A40.toInt())))
            } catch (_: Throwable) { Color(0xFF3A3A40) }
        }
    }
    val bg by androidx.compose.animation.animateColorAsState(tint, tween(700), label = "lensTint")

    // «Жалюзі»: нова обкладинка проявляється смугами поверх старої
    var prevArt by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var curArt by remember { mutableStateOf(np.art?.asImageBitmapSafe()) }
    val blinds = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(np.title, np.art) {
        val next = np.art?.asImageBitmapSafe()
        if (next !== curArt) {
            prevArt = curArt; curArt = next
            blinds.snapTo(0f)
            blinds.animateTo(1f, tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            prevArt = null
        }
    }

    // Позиція: оновлюється плавно, поки грає
    var pos by remember { mutableLongStateOf(np.positionNow(android.os.SystemClock.elapsedRealtime())) }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(np) {
        val start = withFrameMillis { it }
        var last = 0L
        while (isActive) {
            val ms = withFrameMillis { it }
            if (ms - last >= 33) {  // ~30 к/с вистачає для хвилі
                last = ms
                pos = np.positionNow(android.os.SystemClock.elapsedRealtime())
                t = (ms - start) / 1000f
            }
            if (!np.playing) kotlinx.coroutines.delay(500)
        }
    }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val frac = scrub ?: if (np.duration > 0) (pos.toFloat() / np.duration).coerceIn(0f, 1f) else 0f
    val bars = remember(np.title) {
        val rnd = java.util.Random(np.title.hashCode().toLong())
        FloatArray(44) { 0.25f + 0.75f * (0.5f + 0.5f * kotlin.math.sin(it * 0.45f + rnd.nextFloat() * 2f)) * (0.6f + 0.4f * rnd.nextFloat()) }
    }

    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.55f), bg.copy(alpha = 0.12f))))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(
                Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f))
                    .pointerInput(Unit) { detectTapGestures { hub.openPlayer(ctx) } }
            ) {
                val dst = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                prevArt?.let { drawImage(it, dstSize = dst) }
                curArt?.let { img ->
                    val k = blinds.value
                    if (k >= 0.999f || prevArt == null) drawImage(img, dstSize = dst)
                    else {
                        val n = 6; val sw = size.width / n
                        for (i in 0 until n) {
                            // смуги відкриваються з невеликим зсувом одна за одною
                            val local = ((k * 1.4f) - i * 0.07f).coerceIn(0f, 1f)
                            clipRect(i * sw, 0f, i * sw + sw * local, size.height) {
                                drawImage(img, dstSize = dst)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                androidx.compose.animation.AnimatedContent(
                    targetState = np.title to np.artist,
                    transitionSpec = {
                        (androidx.compose.animation.fadeIn(tween(260, 120)) + androidx.compose.animation.slideInVertically(tween(320, 80)) { it / 2 }) togetherWith
                            (androidx.compose.animation.fadeOut(tween(140)) + androidx.compose.animation.slideOutVertically(tween(200)) { -it / 2 })
                    },
                    label = "lensTitle"
                ) { (title, artist) ->
                    Column {
                        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(artist, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // Хвиля-прогрес
        Canvas(
            Modifier.fillMaxWidth().height(30.dp).pointerInput(np.duration) {
                if (np.duration <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    scrub = (down.position.x / size.width).coerceIn(0f, 1f)
                    do {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull() ?: break
                        scrub = (ch.position.x / size.width).coerceIn(0f, 1f)
                        ch.consume()
                    } while (ch.pressed)
                    scrub?.let { hub.seekTo((it * np.duration).toLong()); pos = (it * np.duration).toLong() }
                    scrub = null
                }
            }
        ) {
            val n = bars.size
            val gap = size.width / n
            val bw = gap * 0.55f
            val head = frac * size.width
            for (i in 0 until n) {
                val x = i * gap + (gap - bw) / 2f
                val near = (1f - kotlin.math.abs(x - head) / (gap * 4f)).coerceIn(0f, 1f)
                val live = if (np.playing && scrub == null) 1f + 0.25f * near * kotlin.math.sin(t * 9f + i) else 1f
                val bh = (size.height * bars[i] * live).coerceIn(3f, size.height)
                val played = x + bw / 2f <= head
                drawRoundRect(
                    if (played) Color.White else Color.White.copy(alpha = 0.28f),
                    topLeft = Offset(x, (size.height - bh) / 2f), size = Size(bw, bh), cornerRadius = CornerRadius(bw / 2f)
                )
            }
            if (scrub != null) drawLine(Color.White, Offset(head, 0f), Offset(head, size.height), 2.dp.toPx(), cap = StrokeCap.Round)
        }
        Row(Modifier.fillMaxWidth()) {
            val cur = if (np.duration > 0) (frac * np.duration).toLong() else pos
            Text(android.text.format.DateUtils.formatElapsedTime(cur / 1000), color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            if (np.duration > 0) Text("-" + android.text.format.DateUtils.formatElapsedTime((np.duration - cur).coerceAtLeast(0) / 1000),
                color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            PressButton(Icons.Default.SkipPrevious, false) { hub.previous() }
            Spacer(Modifier.width(18.dp))
            PressButton(if (np.playing) Icons.Default.Pause else Icons.Default.PlayArrow, true) { hub.togglePlay() }
            Spacer(Modifier.width(18.dp))
            PressButton(Icons.Default.SkipNext, false) { hub.next() }
        }
    }
}

private fun android.graphics.Bitmap.asImageBitmapSafe(): androidx.compose.ui.graphics.ImageBitmap? =
    try { asImageBitmap() } catch (_: Throwable) { null }

/** Кнопка, що «втискається» під пальцем (scale 0.94, як у китах). */
@Composable
internal fun PressButton(icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean, onClick: () -> Unit) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.5f, stiffness = 700f), label = "press")
    Box(
        Modifier.graphicsLayer { scaleX = sc; scaleY = sc }
            .size(if (primary) 44.dp else 38.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.10f))
            .clickable(interactionSource = src, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(icon, null, tint = if (primary) Color.Black else Color.White,
            modifier = Modifier.size(if (primary) 26.dp else 22.dp))
    }
}
