package com.dynamicai.launcher.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.CubicBezierEasing

/** Єдині криві руху: швидкий старт із м'яким гальмуванням для появи, розгін для зникнення. */
object Motion {
    val Decel = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val Accel = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/** Анімація появи головного екрана програється один раз за запуск процесу. */
object HomeAnim { @Volatile var played = false }

/** Віджети виїжджають знизу з пружиною по черзі; після першого показу — без анімації. */
fun Modifier.appearStagger(index: Int): Modifier = composed {
    val already = remember { HomeAnim.played }
    var go by remember { mutableStateOf(already) }
    LaunchedEffect(Unit) { if (!go) { delay(40L + index * 70L); go = true } }
    val p by animateFloatAsState(
        if (go) 1f else 0f,
        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "appear"
    )
    graphicsLayer {
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 36.dp.toPx()
    }
}

/** Пружинне «вискакування» вікна/меню: масштаб 0.88 → 1 і поява; closing = true — швидко стискається й гасне. */
fun Modifier.popIn(closing: Boolean = false, origin: TransformOrigin = TransformOrigin(0.5f, 0.6f)): Modifier = composed {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val p by animateFloatAsState(
        if (go && !closing) 1f else 0f,
        if (closing) androidx.compose.animation.core.tween(150, easing = Motion.Accel)
        else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "popIn"
    )
    graphicsLayer {
        alpha = p.coerceIn(0f, 1f)
        val s = 0.88f + 0.12f * p
        scaleX = s; scaleY = s
        transformOrigin = origin
    }
}

/** Закриття з анімацією: спершу [closing] = true (popIn програє зникнення), за 150 мс — onDismiss. */
@Composable
fun rememberAnimatedDismiss(onDismiss: () -> Unit): Pair<Boolean, () -> Unit> {
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(onDismiss)
    return closing to {
        if (!closing) {
            closing = true
            scope.launch { delay(150); current() }
        }
    }
}


/** Стан «перетікання» меню: 0 — крапля в точці дотику, 1 — розкрите меню (за мотивами Glassmenu). */
@Composable
fun rememberMenuMorph(closing: Boolean): androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val p = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(closing) {
        if (closing) p.animateTo(0f, androidx.compose.animation.core.tween(150, easing = Motion.Accel))
        else p.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 380f))
    }
    return p
}

/**
 * Меню «виростає» з точки дотику: обрис плавно розтягується від маленької округлої краплі
 * під пальцем до повного прямокутника меню. Ставиться першим у ланцюжку.
 */
fun Modifier.morphFromPoint(
    p: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    anchorLocal: () -> androidx.compose.ui.geometry.Offset,
    startSize: androidx.compose.ui.unit.Dp = 52.dp,
    corner: androidx.compose.ui.unit.Dp = 22.dp
): Modifier = graphicsLayer {
    val v = p.value
    val a0 = anchorLocal()
    val a = if (a0 == androidx.compose.ui.geometry.Offset.Unspecified) androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        else androidx.compose.ui.geometry.Offset(a0.x.coerceIn(0f, size.width), a0.y.coerceIn(0f, size.height))
    alpha = (v * 4f).coerceIn(0f, 1f)
    if (v < 0.995f) {
        val k = v.coerceIn(0f, 1f)
        val s0 = startSize.toPx()
        fun lerpF(x: Float, y: Float) = x + (y - x) * k
        val l = lerpF(a.x - s0 / 2f, 0f); val t = lerpF(a.y - s0 / 2f, 0f)
        val r = lerpF(a.x + s0 / 2f, size.width); val b = lerpF(a.y + s0 / 2f, size.height)
        val rad = lerpF(s0 / 2f, corner.toPx())
        clip = true
        shape = object : androidx.compose.ui.graphics.Shape {
            override fun createOutline(
                size: androidx.compose.ui.geometry.Size,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                density: androidx.compose.ui.unit.Density
            ) = androidx.compose.ui.graphics.Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(l, t, r, b, androidx.compose.ui.geometry.CornerRadius(rad))
            )
        }
    } else {
        clip = false
        shape = androidx.compose.ui.graphics.RectangleShape
    }
}

/** Вміст меню з'являється в другій половині розкриття і трохи «спливає». */
fun Modifier.morphContent(
    p: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>
): Modifier = graphicsLayer {
    val v = p.value
    alpha = ((v - 0.45f) / 0.55f).coerceIn(0f, 1f)
    translationY = (1f - v.coerceIn(0f, 1f)) * 10.dp.toPx()
}
