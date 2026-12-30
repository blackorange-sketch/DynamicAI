package com.dynamicai.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.ui.theme.AppTheme

/** Рівні мікрофона для хвилі. Пишеться з розпізнавача, читається лише під час малювання — без перекомпонування. */
internal class MicWave(private val n: Int = 40) {
    private val buf = FloatArray(n)
    private var tick by mutableIntStateOf(0)
    private var last = 0f
    fun push(rmsDb: Float) {
        last = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
        System.arraycopy(buf, 1, buf, 0, n - 1); buf[n - 1] = last; tick++
    }
    fun clear() { buf.fill(0f); last = 0f; tick++ }
    fun level() = last
    fun levels(): FloatArray { tick; return buf }
}

@Composable
internal fun MicWaveBars(wave: MicWave, modifier: Modifier = Modifier) {
    val c = AppTheme.colors.accent
    Canvas(modifier) {
        val l = wave.levels(); val w = size.width / l.size
        for (i in l.indices) {
            val h = 2.5.dp.toPx() + (size.height - 2.5.dp.toPx()) * l[i]
            drawRoundRect(c.copy(alpha = 0.15f + 0.65f * i / l.size), Offset(i * w + w * 0.22f, (size.height - h) / 2), Size(w * 0.56f, h), CornerRadius(w * 0.28f))
        }
    }
}

/** Спокійне світіння фону в кольорі стану. Перемальовується лише тоді, коли колір міняється. */
internal fun Modifier.stateGlow(color: () -> Color): Modifier = drawBehind {
    val c = color()
    drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.20f), Color.Transparent), Offset(size.width * 0.5f, size.height * 0.12f), size.width * 0.95f))
    drawRect(Brush.radialGradient(listOf(c.copy(alpha = 0.12f), Color.Transparent), Offset(size.width * 0.15f, size.height), size.width * 0.9f))
}

/** Світла смуга під полем вводу. */
internal fun Modifier.inputGlow(color: Color, strength: () -> Float): Modifier = drawBehind {
    val a = strength(); if (a <= 0.01f) return@drawBehind
    val cy = size.height; val r = size.width * 0.55f
    drawContext.canvas.save(); drawContext.transform.translate(0f, cy); drawContext.transform.scale(1f, 0.16f, Offset(size.width / 2, 0f))
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f * a), Color.Transparent), Offset(size.width / 2, 0f), r), r, Offset(size.width / 2, 0f))
    drawContext.canvas.restore()
}

/** Кроки відповіді: виконані — з галочкою, поточний — із бігучим кільцем. */
@Composable
internal fun AnswerSteps(steps: List<String>) {
    val c = AppTheme.colors
    Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 6.dp)) {
        steps.forEachIndexed { i, s ->
            key(i) {
                val active = i == steps.lastIndex
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { shown = true }
                AnimatedVisibility(shown, enter = fadeIn(tween(220)) + expandVertically(tween(220))) {
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (active) Spinner() else Canvas(Modifier.size(16.dp)) {
                            drawPath(Path().apply { moveTo(size.width * .2f, size.height * .54f); lineTo(size.width * .42f, size.height * .74f); lineTo(size.width * .82f, size.height * .3f) },
                                c.success, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(s.trimEnd('…'), color = if (active) c.textPrimary else c.textMuted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Spinner() {
    val c = AppTheme.colors
    val a = rememberInfiniteTransition(label = "step").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "stepAngle")
    Canvas(Modifier.size(16.dp)) {
        val st = 2.dp.toPx(); val o = Offset(st / 2, st / 2); val s = Size(size.width - st, size.height - st)
        drawArc(c.textPrimary.copy(alpha = 0.12f), 0f, 360f, false, o, s, style = Stroke(st))
        drawArc(c.accent, a.value, 100f, false, o, s, style = Stroke(st, cap = StrokeCap.Round))
    }
}

/** Відповідь, що пишеться просто зараз. */
@Composable
internal fun LiveBubble(text: String) {
    val c = AppTheme.colors
    Box(Modifier.fillMaxWidth()) {
        Text("$text ▍", color = c.textPrimary, fontSize = 13.5.sp, lineHeight = 19.sp,
            modifier = Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)).background(c.glassBackground).padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

/** Приклади запитів. Закінчується пробілом — лишається дописати, інакше надсилається одразу. */
private val IDEAS = listOf(
    "☀️" to "Яка погода сьогодні?", "⏱" to "Постав таймер на 10 хвилин", "📰" to "Які головні новини?",
    "🔔" to "Нагадай ", "🌍" to "Переклади на англійську: ", "💡" to "Поясни простими словами, що таке "
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatWelcome(greeting: String, onIdea: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(greeting, color = c.textPrimary, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text("Говоріть або пишіть", color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IDEAS.forEachIndexed { i, (icon, text) ->
                Text("$icon  ${text.trim().trimEnd(':')}" + if (text.endsWith(' ')) "…" else "", color = c.textPrimary, fontSize = 13.sp,
                    modifier = Modifier.appearStagger(i).clip(RoundedCornerShape(50)).background(c.textPrimary.copy(alpha = 0.08f)).clickable { onIdea(text) }.padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
    }
}
