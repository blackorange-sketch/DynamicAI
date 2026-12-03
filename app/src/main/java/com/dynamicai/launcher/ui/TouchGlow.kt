package com.dynamicai.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * Світло від дотику (за мотивами Glassbar): під пальцем на склі розгоряється м'яка пляма,
 * що їде за пальцем і згасає після відпускання. Дотики не перехоплює — кнопки працюють як раніше.
 * Ставити після clip(...), щоб світло не виходило за форму.
 */
fun Modifier.touchGlow(radius: Dp = 150.dp, strength: Float = 0.16f, color: Color? = null): Modifier = composed {
    val c = color ?: AppTheme.colors.accentLight
    val pos = remember { mutableStateOf(Offset.Unspecified) }
    val a = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pos.value = down.position
                scope.launch { a.animateTo(1f, tween(160)) }
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    pos.value = ch.position
                    if (!ch.pressed) break
                }
                scope.launch { a.animateTo(0f, tween(520)) }
            }
        }
        .drawWithContent {
            val v = a.value
            val p = pos.value
            if (v > 0.01f && p.isSpecified) {
                val r = radius.toPx()
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = strength * v), Color.Transparent), center = p, radius = r), r, p)
            }
            drawContent()
        }
}
