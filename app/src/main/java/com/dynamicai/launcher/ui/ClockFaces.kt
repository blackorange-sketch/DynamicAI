package com.dynamicai.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlin.math.abs

/** Вигляд годинника: "classic" | "flip" | "strip" | "dots". */
val LocalClockStyle = staticCompositionLocalOf { "classic" }
/** Точкові цифри у віджеті ресурсів. */
val LocalDotDigits = staticCompositionLocalOf { false }

@Composable
fun ClockFace(hour: Int, minute: Int, modifier: Modifier = Modifier) {
    val text = "%02d:%02d".format(hour, minute)
    val c = AppTheme.colors
    when (LocalClockStyle.current) {
        "flip" -> Row(modifier.clearAndSetSemantics { contentDescription = text }.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            text.forEachIndexed { i, ch ->
                if (ch == ':') Text(":", color = c.textMuted, fontSize = 24.sp, modifier = Modifier.padding(horizontal = 4.dp))
                else { key(i) { FlipCard(ch) }; if (i == 0 || i == 3) Spacer(Modifier.width(3.dp)) }
            }
        }
        "strip" -> StripClock(hour, minute, modifier.clearAndSetSemantics { contentDescription = text })
        "dots" -> DotText(text, 3.6.dp, c.textPrimary, modifier.padding(vertical = 6.dp))
        else -> RollingText(text, c.textPrimary, 34.sp, FontWeight.Light, modifier)
    }
}

private val CARD_W = 28.dp
private val CARD_H = 42.dp
private val Fall = CubicBezierEasing(0.5f, 0f, 0.6f, 1f)

/** Картка табло: верхня половинка падає й відкриває нову цифру. */
@Composable
private fun FlipCard(ch: Char) {
    var from by remember { mutableStateOf(ch) }
    var to by remember { mutableStateOf(ch) }
    val a = remember { Animatable(1f) }
    LaunchedEffect(ch) { if (ch != to) { from = to; to = ch; a.snapTo(0f); a.animateTo(1f, tween(560, easing = Fall)) } }
    val done by remember { derivedStateOf { a.value >= 1f } }
    val front by remember { derivedStateOf { a.value < 0.5f } }
    Box(Modifier.size(CARD_W, CARD_H)) {
        Half(to, top = true, shade = 0f)
        Half(if (done) to else from, top = false, shade = 0f, modifier = Modifier.align(Alignment.BottomStart))
        if (!done) {
            if (front) Half(from, top = true, shade = 0.18f, modifier = Modifier.graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 1f); rotationX = -180f * a.value; cameraDistance = 14f * density
            }) else Half(to, top = false, shade = 0.10f, modifier = Modifier.align(Alignment.BottomStart).graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 0f); rotationX = 180f * (1f - a.value); cameraDistance = 14f * density
            })
        }
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(1.dp).background(Color.Black.copy(alpha = 0.45f)))
    }
}

@Composable
private fun Half(ch: Char, top: Boolean, shade: Float, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val r = 7.dp
    val bg = lerp(lerp(c.surface, c.textPrimary, if (top) 0.13f else 0.09f), Color.Black, shade)
    Box(
        modifier.size(CARD_W, CARD_H / 2).clip(if (top) RoundedCornerShape(topStart = r, topEnd = r) else RoundedCornerShape(bottomStart = r, bottomEnd = r)).background(bg)
    ) {
        // Повна цифра, від якої видно лише свою половину
        Box(
            Modifier.fillMaxWidth().wrapContentHeight(if (top) Alignment.Top else Alignment.Bottom, unbounded = true).height(CARD_H),
            contentAlignment = Alignment.Center
        ) { Text(ch.toString(), color = c.textPrimary, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** Велика година і стрічка хвилин, що прокручується. */
@Composable
private fun StripClock(hour: Int, minute: Int, modifier: Modifier) {
    val c = AppTheme.colors
    // Лічимо хвилини від першого показу: 59 → 00 іде вперед, а не назад на всю стрічку
    val last = remember { intArrayOf(hour * 60 + minute, 0) }
    val total = hour * 60 + minute
    val delta = ((total - last[0]) % 1440 + 1440) % 1440
    if (delta != 0) { last[1] += if (delta > 720) delta - 1440 else delta; last[0] = total }
    val target = last[1]
    val pos = animateFloatAsState(target.toFloat(), spring(dampingRatio = 0.8f, stiffness = 180f), label = "strip")
    Row(modifier.height(58.dp), verticalAlignment = Alignment.CenterVertically) {
        RollingText("%02d".format(hour), c.textPrimary, 46.sp, FontWeight.Black)
        Box(Modifier.padding(horizontal = 6.dp).size(10.dp, 1.5.dp).background(c.accent))
        Box(Modifier.width(34.dp).fillMaxHeight().clipToBounds(), contentAlignment = Alignment.Center) {
            for (k in target - 2..target + 2) key(k) {
                val m = ((total + (k - target)) % 60 + 60) % 60
                Text(
                    "%02d".format(m), color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer {
                        val d = k - pos.value
                        translationY = d * 22.dp.toPx()
                        alpha = if (abs(d) < 1f) 1f - abs(d) * 0.75f else (0.25f - (abs(d) - 1f) * 0.2f).coerceAtLeast(0f)
                        val s = 1f - 0.18f * abs(d).coerceAtMost(1f); scaleX = s; scaleY = s
                    }
                )
            }
        }
    }
}

private val GLYPHS: Map<Char, List<String>> = mapOf(
    '0' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"), '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"), '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"), '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"), '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"), '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
    ':' to listOf("0", "0", "1", "0", "1", "0", "0"), '.' to listOf("0", "0", "0", "0", "0", "0", "1"), '-' to listOf("000", "000", "000", "111", "000", "000", "000"),
    '%' to listOf("11001", "11001", "00010", "00100", "01000", "10011", "10011")
)

/** Цифри з точок: під час зміни кожна точка гасне й загоряється у свій момент. */
@Composable
fun DotText(text: String, pitch: Dp, color: Color, modifier: Modifier = Modifier) {
    var prev by remember { mutableStateOf(text) }
    var cur by remember { mutableStateOf(text) }
    val t = remember { Animatable(1f) }
    LaunchedEffect(text) { if (text != cur) { prev = cur; cur = text; t.snapTo(0f); t.animateTo(1f, tween(520)) } }
    fun cols(s: String) = s.sumOf { (GLYPHS[it]?.get(0)?.length ?: 3) + 1 } - 1
    Canvas(modifier.size(pitch * cols(cur).coerceAtLeast(1), pitch * 7).clearAndSetSemantics { contentDescription = text }) {
        val p = pitch.toPx(); var x0 = 0; val k = t.value
        cur.forEachIndexed { i, ch ->
            val g = GLYPHS[ch]; val w = g?.get(0)?.length ?: 3
            // Порівнюємо з кінця: одиниці з одиницями, навіть якщо число стало довшим
            val old = prev.getOrNull(prev.length - cur.length + i)?.let { GLYPHS[it] }?.takeIf { it[0].length == w }
            if (g != null) for (r in 0 until 7) for (q in 0 until w) {
                val on = g[r][q] == '1'; val was = old != null && old[r][q] == '1'
                val seed = ((i * 31 + r * 7 + q * 13) % 17) / 17f
                val u = ((k - seed * 0.55f) / 0.45f).coerceIn(0f, 1f)
                val v = (if (was) 1f - u else 0f).coerceAtLeast(if (on) (if (was) 1f else u) else 0f)
                val at = Offset((x0 + q + 0.5f) * p, (r + 0.5f) * p)
                drawCircle(color.copy(alpha = color.alpha * 0.10f), p * 0.22f, at)
                if (v > 0.01f) drawCircle(color, p * 0.42f * v, at)
            }
            x0 += w + 1
        }
    }
}
