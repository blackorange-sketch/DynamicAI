package com.dynamicai.launcher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlin.math.cos
import kotlin.math.sin

/** Котушка завантаження: нитка намотується, моток товщає. Рухається лише разом із прогресом, без вічної анімації. */
@Composable
internal fun SpoolProgress(percent: Int, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    val f by animateFloatAsState((percent / 100f).coerceIn(0f, 1f), tween(900), label = "spool")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension / 2f * 0.92f
            val core = r * 0.52f
            val o = Offset(size.width - r - 1f, size.height / 2)
            val wound = core + (r * 0.94f - core) * f
            drawCircle(c.textPrimary.copy(alpha = 0.08f), r, o)
            drawCircle(c.textPrimary.copy(alpha = 0.16f), r, o, style = Stroke(1.2f * density))
            // Витки
            drawCircle(Brush.radialGradient(0f to c.accentDark, (core / wound).coerceAtMost(0.98f) to c.accentDark, 1f to lerp(c.accent, androidx.compose.ui.graphics.Color.White, 0.2f), center = o, radius = wound), wound, o)
            var k = core + 2.2f * density
            while (k < wound) { drawCircle(c.surface.copy(alpha = 0.22f), k, o, style = Stroke(0.7f * density)); k += 2.2f * density }
            // Вушка щічок обертаються: по них видно рух
            val turn = f * 360f * 9f
            for (i in 0..2) {
                val a = Math.toRadians(turn + i * 120.0)
                drawCircle(c.surface.copy(alpha = 0.55f), 1.6f * density, Offset(o.x + cos(a).toFloat() * (core + 3f * density), o.y + sin(a).toFloat() * (core + 3f * density)))
            }
            // Нитка підходить згори по дотичній
            if (f < 0.999f) drawLine(lerp(c.accent, androidx.compose.ui.graphics.Color.White, 0.3f), Offset(0f, o.y - wound - 1.5f * density), Offset(o.x, o.y - wound), 1.6f * density, StrokeCap.Round)
            drawCircle(c.surface, core, o)
        }
        // Моток притиснутий праворуч, тож підпис стоїть у його центрі
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.matchParentSize()) {}
            Text(if (percent >= 100) "✓" else "$percent", color = c.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
        }
    }
}
