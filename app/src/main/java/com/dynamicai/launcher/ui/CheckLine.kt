package com.dynamicai.launcher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.ui.theme.AppTheme

/** Рядок справи: галочка домальовується, а лінія перекреслює текст зліва направо. */
@Composable
internal fun CheckLine(text: String, checked: Boolean, strike: Boolean = true, maxLines: Int = Int.MAX_VALUE, onToggle: () -> Unit) {
    val c = AppTheme.colors
    val p by animateFloatAsState(if (checked) 1f else 0f, tween(320, easing = Motion.Standard), label = "check")
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox) { onToggle() }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(18.dp)) {
            val r = CornerRadius(5.dp.toPx())
            drawRoundRect(c.accent.copy(alpha = 0.85f * p), cornerRadius = r)
            drawRoundRect(c.textMuted.copy(alpha = 1f - p), cornerRadius = r, style = Stroke(1.5.dp.toPx()))
            if (p > 0f) {
                val path = Path().apply { moveTo(size.width * .25f, size.height * .53f); lineTo(size.width * .43f, size.height * .70f); lineTo(size.width * .76f, size.height * .32f) }
                val m = PathMeasure().apply { setPath(path, false) }
                val part = Path(); m.getSegment(0f, m.length * p, part, true)
                drawPath(part, c.surface, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text, fontSize = 14.sp, lineHeight = 19.sp, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            color = androidx.compose.ui.graphics.lerp(c.textPrimary, c.textMuted, if (strike) p else 0f), onTextLayout = { layout = it },
            modifier = Modifier.weight(1f).drawWithContent {
                drawContent()
                val l = layout
                if (strike && p > 0f && l != null) {
                    val total = (0 until l.lineCount).sumOf { (l.getLineRight(it) - l.getLineLeft(it)).toDouble() }.toFloat()
                    var left = total * p
                    for (i in 0 until l.lineCount) {
                        val a = l.getLineLeft(i); val w = minOf(left, l.getLineRight(i) - a)
                        if (w <= 0f) break
                        val y = (l.getLineTop(i) + l.getLineBottom(i)) / 2
                        drawLine(c.textMuted, Offset(a, y), Offset(a + w, y), 1.5.dp.toPx()); left -= w
                    }
                }
            }
        )
    }
}
