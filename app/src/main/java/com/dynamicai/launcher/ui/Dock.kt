package com.dynamicai.launcher.ui

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import com.dynamicai.launcher.ui.theme.AppTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.dynamicai.launcher.model.AppInfo
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.material3.Text
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType

data class DockItem(
    val id: String,
    val label: String,
    val icon: Drawable?,
    val isFolder: Boolean,
    val bitmap: Bitmap? = null
)

@Composable
fun Dock(
    items: List<DockItem>,
    iconSizeDp: Int,
    onLaunch: (DockItem) -> Unit,
    onSearch: () -> Unit,
    onRecent: () -> Unit,
    showRecentButton: Boolean = true,
    onSwipeUp: () -> Unit,
    onLongClick: (DockItem) -> Unit = {},
    appeared: Boolean = true,
    badges: Map<String, Int> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val style = LocalGridStyle.current
    val dockShape = RoundedCornerShape(style.dockCornerDp.dp)
    val dockPicture = com.dynamicai.launcher.ui.theme.PhoneTheme.active?.dock   // тло дока з теми телефона

    // Лінза (за мотивами Lens): ведеш пальцем по доку — іконки під ним пружно збільшуються,
    // відпускаєш — відкривається та, що під пальцем. Звичайний тап працює як раніше.
    val lensX = remember { mutableStateOf(Float.NaN) }          // x пальця у координатах вікна
    val lensK = remember { Animatable(0f) }                      // сила лінзи 0..1
    val centers = remember { mutableStateMapOf<Int, Float>() }   // центри іконок (x у вікні)
    var rowLeft by remember { mutableStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val iconPx = with(LocalDensity.current) { iconSizeDp.dp.toPx() }
    val currentItems by rememberUpdatedState(items)
    val currentLaunch by rememberUpdatedState(onLaunch)
    val currentSwipeUp by rememberUpdatedState(onSwipeUp)
    fun lensScale(i: Int): Float {
        val k = lensK.value
        if (k < 0.001f || lensX.value.isNaN()) return 1f
        val c = centers[i] ?: return 1f
        val d = (c - lensX.value) / (iconPx * 1.25f)
        return 1f + 0.42f * k * kotlin.math.exp(-d * d)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowLeft = it.positionInWindow().x }
            .pointerInput(Unit) {
                var moved = 0f
                var fired = false
                detectVerticalDragGestures(onDragStart = { moved = 0f; fired = false }) { _, dragAmount ->
                    moved += dragAmount
                    if (!fired && moved < -32.dp.toPx()) { fired = true; currentSwipeUp() }
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var magnifying = false
                    var lastHover = -1
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val dx = ch.position.x - down.position.x
                        val dy = ch.position.y - down.position.y
                        if (!magnifying && kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            magnifying = true
                            scope.launch { lensK.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
                        }
                        if (magnifying) {
                            lensX.value = rowLeft + ch.position.x
                            ch.consume()   // іконки не отримають «тап», поки водимо лінзою
                            val hover = centers.minByOrNull { kotlin.math.abs(it.value - lensX.value) }?.key ?: -1
                            if (hover != lastHover && hover >= 0) {
                                lastHover = hover
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        if (!ch.pressed) break
                    }
                    if (magnifying) {
                        val target = centers.minByOrNull { kotlin.math.abs(it.value - lensX.value) }
                        if (target != null && kotlin.math.abs(target.value - lensX.value) < iconPx * 0.9f) {
                            currentItems.getOrNull(target.key)?.let { currentLaunch(it) }
                        }
                        scope.launch { lensK.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .then(
                if (dockPicture != null) Modifier
                    .clip(dockShape)
                    .drawBehind {
                        dockPicture.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                        dockPicture.alpha = (style.dockOpacity * 255).toInt().coerceIn(0, 255)
                        dockPicture.draw(drawContext.canvas.nativeCanvas)
                    }
                else Modifier
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AppTheme.colors.glassBackground.copy(alpha = AppTheme.colors.glassBackground.alpha * style.dockOpacity),
                                AppTheme.colors.glassBackgroundAlt.copy(alpha = AppTheme.colors.glassBackgroundAlt.alpha * style.dockOpacity)
                            )
                        ),
                        shape = dockShape
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AppTheme.colors.textSecondary,
                                AppTheme.colors.glassBorder.copy(alpha = 0.5f)
                            )
                        ),
                        shape = dockShape
                    )
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(style.dockGapDp.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Кнопка пошуку — акцентна
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(iconSizeDp.dp)
                .clip(CircleShape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            AppTheme.colors.accent.copy(alpha = 0.4f),
                            AppTheme.colors.accentDark.copy(alpha = 0.15f)
                        )
                    )
                )
                .clickable(onClick = onSearch)
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = "Пошук",
                tint = AppTheme.colors.accentLight,
                modifier = Modifier.size((iconSizeDp * 0.5f).dp)
            )
        }

        // Кнопка Recent (опційна)
        if (showRecentButton) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(iconSizeDp.dp)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                AppTheme.colors.purple.copy(alpha = 0.4f),
                                AppTheme.colors.purple.copy(alpha = 0.15f)
                            )
                        )
                    )
                    .pressable { onRecent() }
            ) {
                Icon(
                    Icons.Default.Menu,
                    contentDescription = "Нещодавні",
                    tint = AppTheme.colors.purple.copy(alpha = 0.7f),
                    modifier = Modifier.size((iconSizeDp * 0.5f).dp)
                )
            }
        }

        items.forEachIndexed { index, item ->
            val itemAlpha by animateFloatAsState(
                targetValue = if (appeared) 1f else 0f,
                animationSpec = tween(durationMillis = 340, delayMillis = 40 + index * 45, easing = Motion.Decel),
                label = "dockItem$index"
            )
            if (item.isFolder) {
                IconPlate(iconSizeDp, Modifier
                            .flyIn(4 + index, 40f)
                            .onGloballyPositioned { centers[index] = it.positionInWindow().x + it.size.width / 2f }
                            .graphicsLayer {
                            alpha = itemAlpha
                            val lens = lensScale(index)
                            val sc = (0.7f + 0.3f * itemAlpha) * lens
                            scaleX = sc; scaleY = sc
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            translationY = (1f - itemAlpha) * 14.dp.toPx() - (lens - 1f) * 10.dp.toPx()
                        }, Modifier.pressable { onLaunch(item) }) {
                    item.bitmap?.let {
                        Icon(
                            bitmap = remember(it) { it.asImageBitmap() },
                            contentDescription = item.label,
                            tint = Color.Unspecified,
                            modifier = Modifier.size((iconSizeDp * 0.6f).dp)
                        )
                    }
                }
            } else {
                item.bitmap?.let {
                    IconPlate(
                        iconSizeDp,
                        pkg = item.id,
                        modifier = Modifier
                            .flyIn(4 + index, 40f)
                            .onGloballyPositioned { centers[index] = it.positionInWindow().x + it.size.width / 2f }
                            .graphicsLayer {
                            alpha = itemAlpha
                            val lens = lensScale(index)
                            val sc = (0.7f + 0.3f * itemAlpha) * lens
                            scaleX = sc; scaleY = sc
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            translationY = (1f - itemAlpha) * 14.dp.toPx() - (lens - 1f) * 10.dp.toPx()
                        },
                        innerModifier = Modifier.pressable(
                            onTap = { onLaunch(item) },
                            onLongPress = { onLongClick(item) }
                        )
                    ) {
                        Icon(
                            bitmap = remember(it) { it.asImageBitmap() },
                            contentDescription = item.label,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(iconSizeDp.dp).iconShape()
                        )
                        val n = badges[item.id] ?: 0
                        if (n > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                    .clip(CircleShape)
                                    .background(AppTheme.colors.accent)
                                    .padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    if (n > 9) "9+" else n.toString(),
                                    color = Color.White,
                                    fontSize = TextUnit(10f, TextUnitType.Sp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
