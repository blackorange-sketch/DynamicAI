package com.dynamicai.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Світне кільце часу: м'який хвіст, яскрава голівка, поділки. Малюється лише при зміні [fraction]. */
@Composable
internal fun LumenRing(fraction: () -> Float, from: Color, to: Color, track: Color, stroke: Dp = 5.dp, ticks: Boolean = false, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val f = fraction().coerceIn(0f, 1f)
        val st = stroke.toPx()
        val pad = st * 1.6f + if (ticks) 6.dp.toPx() else 0f
        val r = size.minDimension / 2f - pad
        val c = center
        val tl = Offset(c.x - r, c.y - r); val sz = Size(r * 2, r * 2)
        drawCircle(track, r, c, style = Stroke(st * 0.5f))
        if (ticks) for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 - 90)
            val rr = r + pad - 2.dp.toPx(); val big = i % 15 == 0
            val lit = i / 60f <= f && f > 0f
            drawCircle((if (lit) from else track).copy(alpha = if (big) 0.9f else if (lit) 0.6f else 0.35f), (if (big) 1.4.dp else 0.8.dp).toPx(),
                Offset(c.x + cos(a).toFloat() * rr, c.y + sin(a).toFloat() * rr))
        }
        if (f <= 0.001f) return@Canvas
        // Градієнт починається зверху; невеликий зсув ховає шов під круглим кінцем лінії
        rotate(-90f - 4f, c) {
            val brush = Brush.sweepGradient(0f to to.copy(alpha = 0.25f), (f * 0.98f).coerceAtLeast(0.02f) to from, 1f to from, center = c)
            drawArc(brush, 4f, 360f * f, false, tl, sz, alpha = 0.22f, style = Stroke(st * 2.6f, cap = StrokeCap.Round))
            drawArc(brush, 4f, 360f * f, false, tl, sz, style = Stroke(st, cap = StrokeCap.Round))
        }
        val h = Math.toRadians(360.0 * f - 90)
        val head = Offset(c.x + cos(h).toFloat() * r, c.y + sin(h).toFloat() * r)
        drawCircle(Brush.radialGradient(listOf(from.copy(alpha = 0.55f), Color.Transparent), head, st * 2.4f), st * 2.4f, head)
        drawCircle(Color.White, st * 0.42f, head)
    }
}
