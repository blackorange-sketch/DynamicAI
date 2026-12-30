package com.dynamicai.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.ui.theme.AppTheme

/** Перемикач, що розжарюється: за ручкою тече розплав, спалахує й холоне до кольору акценту. */
@Composable
internal fun GlowSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val on by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 420f), label = "switch")
    val heat = remember { Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(checked) {
        if (first) { first = false; return@LaunchedEffect }
        if (checked) { heat.snapTo(1f); heat.animateTo(0f, tween(1100)) } else heat.snapTo(0f)
    }
    Canvas(modifier.size(54.dp, 34.dp)) {
        val m = 3.dp.toPx(); val h = size.height - m * 2; val w = size.width - m * 2
        val r = h / 2; val k = on.coerceIn(0f, 1f); val hot = heat.value
        val kx = m + r + (w - h) * on; val cy = size.height / 2
        // Відсвіт навколо
        if (k > 0f) drawRoundRect(c.accent.copy(alpha = (0.14f + 0.30f * hot) * k), Offset.Zero, size, CornerRadius(size.height / 2))
        drawRoundRect(c.textPrimary.copy(alpha = 0.13f), Offset(m, m), Size(w, h), CornerRadius(r))
        if (k > 0.01f) drawRoundRect(
            Brush.horizontalGradient(
                listOf(lerp(c.accentDark, c.accent, 0.4f + 0.6f * hot), lerp(c.accent, Color.White, 0.55f * hot)), m, kx + r
            ), Offset(m, m), Size(kx + r - m, h), CornerRadius(r), alpha = k
        )
        val kr = r - 3.dp.toPx()
        val base = lerp(lerp(c.surface, c.textPrimary, 0.45f), Color.White, 0.75f * k)
        drawCircle(Color.Black.copy(alpha = 0.22f), kr + 1.dp.toPx(), Offset(kx, cy + 1.dp.toPx()))
        drawCircle(Brush.verticalGradient(listOf(lerp(base, Color.White, 0.25f), base), cy - kr, cy + kr), kr, Offset(kx, cy))
        if (k > 0f) drawCircle(lerp(c.accent, Color.White, hot * 0.6f).copy(alpha = 0.8f * k), kr, Offset(kx, cy), style = Stroke(1.2.dp.toPx()))
    }
}
