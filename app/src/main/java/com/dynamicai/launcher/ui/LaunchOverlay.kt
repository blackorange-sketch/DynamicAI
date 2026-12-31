package com.dynamicai.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.ui.theme.AppTheme

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Відкриття програми: вікно виростає з її іконки (див. [LaunchMotion]), стіл позаду темніє.
 * Іконка їде разом із вікном до середини — туди, де її покаже й заставка самої програми.
 */
@Composable
fun LaunchOverlay() {
    val app = LaunchMotion.app ?: return
    val visible by remember { derivedStateOf { LaunchMotion.size.value > 0.001f || LaunchMotion.place.value > 0.001f } }
    if (!visible) return
    val bg = AppTheme.colors.background
    val image = remember(app) { app.bitmap?.asImageBitmap() }
    Canvas(Modifier.fillMaxSize()) {
        val from = LaunchMotion.from
        val p = LaunchMotion.size.value
        val q = LaunchMotion.place.value
        val k = LaunchMotion.depth
        drawRect(Color.Black.copy(alpha = 0.42f * k))
        val w = lerp(from.width, size.width, p).coerceAtLeast(from.width * 0.6f)
        val h = lerp(from.height, size.height, p).coerceAtLeast(from.height * 0.6f)
        val cx = lerp(from.center.x, size.width / 2f, q)
        val cy = lerp(from.center.y, size.height / 2f, q)
        val radius = lerp(from.width * 0.28f, 0f, LaunchMotion.corner.value.coerceIn(0f, 1f)).coerceAtLeast(if (p < 0.98f) 10.dp.toPx() else 0f)
        // Заливка з'являється швидко, щоб іконка спершу лишалась «на місці»
        val fill = (p * 5f).coerceIn(0f, 1f)
        for (i in 1..4) {
            val grow = i * 5.dp.toPx() * (1f - k * 0.6f)
            drawRoundRect(
                Color.Black.copy(alpha = 0.1f * (1f - k) * fill), Offset(cx - w / 2f - grow, cy - h / 2f - grow + 3.dp.toPx()),
                Size(w + grow * 2, h + grow * 2), CornerRadius(radius + grow)
            )
        }
        drawRoundRect(bg.copy(alpha = fill), Offset(cx - w / 2f, cy - h / 2f), Size(w, h), CornerRadius(radius))
        if (image != null) {
            val side = (from.width * (1f + 0.7f * p.coerceAtLeast(-0.2f))).toInt().coerceAtLeast(1)
            drawImage(
                image, dstOffset = IntOffset((cx - side / 2f).toInt(), (cy - side / 2f).toInt()), dstSize = IntSize(side, side),
                alpha = (1.7f - p * 1.5f).coerceIn(0f, 1f)
            )
        }
    }
}
