package com.dynamicai.launcher.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.max

private class LastTouch { var at = 0L; var pos = Offset.Zero }

/**
 * Нова тема накриває екран колом із точки дотику. Старий вигляд — знімок вікна, що зникає під колом,
 * тож інтерфейс будується один раз, а не двічі.
 */
@Composable
fun ThemeReveal(theme: String, accent: Int, content: @Composable (theme: String, accent: Int) -> Unit) {
    var shown by remember { mutableStateOf(theme to accent) }
    var old by remember { mutableStateOf<ImageBitmap?>(null) }
    val p = remember { Animatable(1f) }
    val touch = remember { LastTouch() }
    val view = LocalView.current
    LaunchedEffect(theme, accent) {
        if (shown == theme to accent) return@LaunchedEffect
        // Хвиля — лише у відповідь на дотик; зміни «самі собою» (відновлення з копії) без ефектів
        val shot = if (SystemClock.uptimeMillis() - touch.at < 1_500L) (view.context as? Activity)?.window?.let { snapshot(it, view) } else null
        if (shot != null) { p.snapTo(0f); old = shot }
        shown = theme to accent
        if (shot != null) try {
            withFrameNanos { }   // перший кадр із новою темою важчий — не з'їдаємо ним початок анімації
            p.animateTo(1f, tween(620, easing = Motion.Standard))
        } finally { old = null }
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() }?.let { touch.at = SystemClock.uptimeMillis(); touch.pos = it.position }
                }
            }
            .drawWithContent {
                val o = old
                if (o == null) { drawContent(); return@drawWithContent }
                val c = touch.pos
                val far = hypot(max(c.x, size.width - c.x), max(c.y, size.height - c.y))
                val r = far * p.value
                val hole = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
                clipPath(hole) { this@drawWithContent.drawContent() }
                clipPath(hole, ClipOp.Difference) { drawImage(o) }
                drawCircle(Color.White.copy(alpha = 0.35f * (1f - p.value)), r, c, style = Stroke(2.dp.toPx()))
            }
    ) { content(shown.first, shown.second) }
}

private suspend fun snapshot(window: Window, view: View): ImageBitmap? {
    if (view.width <= 0 || view.height <= 0) return null
    val at = IntArray(2).also { view.getLocationInWindow(it) }
    return suspendCancellableCoroutine { cont ->
        try {
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, Rect(at[0], at[1], at[0] + view.width, at[1] + view.height), b, { res ->
                if (cont.isActive) cont.resume(if (res == PixelCopy.SUCCESS) b.asImageBitmap() else null)
            }, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) { if (cont.isActive) cont.resume(null) }
    }
}
