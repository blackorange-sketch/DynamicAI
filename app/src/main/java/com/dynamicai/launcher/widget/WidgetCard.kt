package com.dynamicai.launcher.widget

import com.dynamicai.launcher.ui.touchGlow

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.ui.theme.AppTheme

/** Єдиний вигляд картки віджета (скло). Кольори беруться з поточної теми. */
val WidgetShape = RoundedCornerShape(24.dp)

fun Modifier.widgetCard(): Modifier = composed {
    // Кут картки з теми телефона, якщо вона його задає
    val corner = com.dynamicai.launcher.ui.theme.PhoneTheme.active?.theme?.cardCorner ?: 0f
    val shape = if (corner > 0f) androidx.compose.foundation.shape.RoundedCornerShape(corner.coerceIn(4f, 36f).dp) else WidgetShape
    this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(AppTheme.colors.glassBackground, AppTheme.colors.glassBackgroundAlt)))
        .touchGlow()
        .border(0.5.dp, AppTheme.colors.glassBorder, shape)
}
