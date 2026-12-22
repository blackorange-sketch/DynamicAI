package com.dynamicai.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Набір рядків для всіх сторінок налаштувань. Правило: ліворуч — що це, під назвою — поточне значення
 * або одне коротке пояснення, праворуч — перемикач чи стрілка. Рідкісне ховається в [MoreSection].
 */

/** Група: заголовок і картка з рядками. */
@Composable
internal fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (title != null) GlassSectionHeader(title) else Spacer(Modifier.height(12.dp))
    GlassCard(content = content)
}

@Composable
private fun RowTexts(title: String, subtitle: String?, modifier: Modifier, titleColor: Color = AppTheme.colors.textPrimary) {
    Column(modifier) {
        Text(title, color = titleColor, fontSize = 15.sp, lineHeight = 20.sp)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, color = AppTheme.colors.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

private val RowPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)

/** Перемикач. Натискається весь рядок. */
@Composable
internal fun ToggleRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp).padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowTexts(title, subtitle, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AppTheme.colors.textPrimary,
                checkedTrackColor = AppTheme.colors.accent
            )
        )
    }
}

/** Перехід на іншу сторінку або дія. */
@Composable
internal fun LinkRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color = AppTheme.colors.accent,
    danger: Boolean = false,
    arrow: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 52.dp).padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(14.dp))
        }
        RowTexts(
            title, subtitle, Modifier.weight(1f),
            titleColor = when {
                !enabled -> AppTheme.colors.textMuted
                danger -> AppTheme.colors.danger
                else -> AppTheme.colors.textPrimary
            }
        )
        if (arrow) Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = AppTheme.colors.textMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.clip(shape)
            .background(if (selected) AppTheme.colors.accent.copy(alpha = 0.28f) else AppTheme.colors.textPrimary.copy(alpha = 0.06f))
            .border(1.dp, if (selected) AppTheme.colors.accent else Color.Transparent, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = AppTheme.colors.textPrimary, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Вибір з кількох коротких варіантів прямо в рядку. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, value: T, subtitle: String? = null, onPick: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(RowPadding)) {
        RowTexts(title, subtitle, Modifier)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, label) -> ChoiceChip(label, id == value) { if (id != value) onPick(id) } }
        }
    }
}

/** Вибір із довгого списку: у рядку видно поточне значення, список відкривається у вікні. */
@Composable
internal fun <T> PickRow(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LinkRow(title, options.firstOrNull { it.first == value }?.second ?: "Не вибрано") { open = true }
    if (open) {
        AnimatedAlertDialog(
            onDismissRequest = { open = false },
            containerColor = AppTheme.colors.surface,
            title = { Text(title, color = AppTheme.colors.textPrimary, fontSize = 18.sp) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    options.forEach { (id, label) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.RadioButton) { open = false; if (id != value) onPick(id) }
                                .padding(horizontal = 8.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = AppTheme.colors.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            if (id == value) Icon(Icons.Default.Check, contentDescription = "Вибрано", tint = AppTheme.colors.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Закрити", color = AppTheme.colors.accent) } }
        )
    }
}

/**
 * Повзунок по готових значеннях. Зберігає лише тоді, коли значення справді змінилось:
 * раніше кожен піксель руху переписував усі налаштування на диск.
 */
@Composable
internal fun <T : Number> SliderRow(title: String, value: T, values: List<T>, format: (T) -> String, onChange: (T) -> Unit) {
    val index = values.indices.minByOrNull { abs(values[it].toFloat() - value.toFloat()) } ?: 0
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = AppTheme.colors.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(format(value), color = AppTheme.colors.accent, fontSize = 13.sp)
        }
        Slider(
            value = index.toFloat(),
            onValueChange = { v ->
                val i = v.roundToInt().coerceIn(0, values.lastIndex)
                if (i != index) onChange(values[i])
            },
            valueRange = 0f..values.lastIndex.toFloat(),
            steps = (values.size - 2).coerceAtLeast(0),
            modifier = Modifier.height(32.dp),
            colors = SliderDefaults.colors(thumbColor = AppTheme.colors.accent, activeTrackColor = AppTheme.colors.accent)
        )
    }
}

/** Поле вводу; [secret] приховує введене (ключі API). */
@Composable
internal fun FieldRow(title: String, value: String, placeholder: String, secret: Boolean = false, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(RowPadding)) {
        Text(title, color = AppTheme.colors.textPrimary, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = TextStyle(color = AppTheme.colors.textPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(AppTheme.colors.accent),
            singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(AppTheme.colors.textPrimary.copy(alpha = 0.07f))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = AppTheme.colors.textMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        )
    }
}

/** Пояснення під рядками. */
@Composable
internal fun NoteText(text: String, color: Color = AppTheme.colors.textSecondary) {
    Text(text, color = color, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
}

/** Згорнута частина картки. Вміст створюється лише після розгортання, тож сторінка відкривається швидше. */
@Composable
internal fun MoreSection(title: String = "Додатково", content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = 48.dp).padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = AppTheme.colors.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Icon(
            if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (open) "Згорнути" else "Розгорнути",
            tint = AppTheme.colors.accent, modifier = Modifier.size(20.dp)
        )
    }
    if (open) Column(Modifier.fillMaxWidth(), content = content)
}

/** 1_436_000_000 → «1.4 ГБ», 614_000_000 → «614 МБ». */
internal fun formatModelSize(bytes: Long): String =
    if (bytes >= 1_000_000_000L) "%.1f ГБ".format(bytes / 1_000_000_000.0) else "${bytes / 1_000_000} МБ"
