package com.dynamicai.launcher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynamicai.launcher.AppListViewModel
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.macro.MacroStorage
import com.dynamicai.launcher.ui.theme.AppTheme
import com.dynamicai.launcher.ui.theme.PhoneTheme
import kotlinx.coroutines.launch

private val ICON_SIZES = listOf(28, 32, 36, 40, 44, 48, 52, 56, 64, 72, 80)
private val fmtDp: (Int) -> String = { "$it dp" }
private val fmtPercent: (Int) -> String = { "$it%" }

/** Налаштування → Вигляд: тема, фон, іконки, анімації. */
@Composable
internal fun ColumnScope.LookPage(vm: AppListViewModel, settings: LauncherSettings, onChange: (LauncherSettings) -> Unit, actions: SettingsActions) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            CustomBackgroundLoader.saveFromUri(ctx, uri)?.let { onChange(settings.copy(backgroundImageUri = it)) }
        }
    }

    val phone = PhoneTheme.look
    SettingsGroup("Тема телефона") {
        ToggleRow(
            "Вигляд із Nubia Themes", settings.phoneTheme,
            phone?.theme?.name?.takeIf { it.isNotBlank() }?.let { "Зараз: $it" } ?: "Кольори, форма, док, годинник"
        ) { onChange(settings.copy(phoneTheme = it)) }
        if (phone == null) NoteText("Теми ще немає. Натисніть «Застосувати» в Nubia Themes, і лаунчер підхопить її сам.")
        else if (settings.phoneTheme) {
            if (phone.clock != null) ToggleRow("Годинник теми", settings.phoneThemeClock) { onChange(settings.copy(phoneThemeClock = it)) }
            if (phone.hasWallpaper && settings.backgroundImageUri.isNotBlank()) {
                ToggleRow("Шпалери теми", settings.phoneThemeWallpaper, "Замість вашого фото") { onChange(settings.copy(phoneThemeWallpaper = it)) }
            }
        }
    }

    SettingsGroup("Тема") {
        ChoiceRow(
            "Кольори",
            listOf("glass_dark" to "Темна", "glass_light" to "Світла", "glass_amoled" to "AMOLED", "glass_ocean" to "Океан", "glass_dynamic" to "Зі шпалер"),
            settings.appTheme
        ) { onChange(settings.copy(appTheme = it)) }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            if ((PhoneTheme.active?.theme?.accent ?: 0) != 0) {
                Text("Акцент зараз задає тема телефона", color = AppTheme.colors.textSecondary, fontSize = 13.sp)
            } else {
                Text("Акцент (A — колір теми)", color = AppTheme.colors.textPrimary, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                AccentPicker(settings.accentColor) { onChange(settings.copy(accentColor = it)) }
            }
        }
    }

    SettingsGroup("Фон") {
        LinkRow(if (settings.backgroundImageUri.isBlank()) "Вибрати фото" else "Змінити фото") {
            photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (settings.backgroundImageUri.isNotBlank()) {
            SliderRow("Розмиття", settings.wallpaperBlurRadius, listOf(0, 20, 40, 60, 80, 100), { "$it" }) { onChange(settings.copy(wallpaperBlurRadius = it)) }
            LinkRow("Прибрати фото", danger = true, arrow = false) {
                scope.launch { CustomBackgroundLoader.clear(ctx); onChange(settings.copy(backgroundImageUri = "")) }
            }
        }
        SliderRow("Затемнення", settings.backgroundAlphaPercent, listOf(0, 20, 40, 60, 80, 100), fmtPercent) { onChange(settings.copy(backgroundAlphaPercent = it)) }
        LinkRow("Шпалери й відео", "Системні шпалери або відео на фоні") { actions.openWallpaper() }
    }

    SettingsGroup("Іконки") {
        if (settings.uniformIcons) {
            SliderRow("Розмір", settings.menuIconSizeDp, ICON_SIZES, fmtDp) { onChange(settings.copy(iconSizeDp = it, dockIconSizeDp = it, menuIconSizeDp = it)) }
        } else {
            SliderRow("Розмір у сітці", settings.menuIconSizeDp, ICON_SIZES, fmtDp) { onChange(settings.copy(menuIconSizeDp = it)) }
        }
        ChoiceRow("Форма", listOf("original" to "Оригінал", "circle" to "Коло", "squircle" to "Заокруглена", "square" to "Квадрат"), settings.iconShape) {
            onChange(settings.copy(iconShape = it))
        }
        ToggleRow("Показувати назви", settings.showLabels) { onChange(settings.copy(showLabels = it)) }
        SliderRow("Розмір тексту", settings.fontSizeSp, listOf(14, 16, 18, 20, 22, 24), { "$it" }) { onChange(settings.copy(fontSizeSp = it)) }
        LinkRow("Розміри й відступи", "Окремо для списку, сітки й дока") { actions.openPage("look:grid") }
        var redrawing by remember { mutableStateOf(false) }
        LinkRow(
            if (redrawing) "Оновлюю іконки…" else "Оновити іконки", "Якщо після зміни теми телефона лишилися старі",
            arrow = false, enabled = !redrawing
        ) { redrawing = true; vm.refreshIcons { redrawing = false } }
    }

    SettingsGroup("Анімації") {
        SliderRow("Швидкість", settings.animSpeedPercent, listOf(0, 50, 75, 100, 150, 200), { if (it == 0) "вимкнено" else "$it%" }) {
            onChange(settings.copy(animSpeedPercent = it))
        }
        ToggleRow("Паралакс між сторінками", settings.pageParallax) { onChange(settings.copy(pageParallax = it)) }
        ToggleRow("Жива аврора на фоні", settings.liveAurora, "Витрачає більше батареї") { onChange(settings.copy(liveAurora = it)) }
    }
}

/** Вигляд → Розміри й відступи, з живим прикладом угорі. */
@Composable
internal fun ColumnScope.GridPage(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    SettingsGroup { GridStylePreview() }
    SettingsGroup("Розмір іконок") {
        ToggleRow("Однаковий усюди", settings.uniformIcons) {
            onChange(
                if (it) settings.copy(uniformIcons = true, iconSizeDp = settings.menuIconSizeDp, dockIconSizeDp = settings.menuIconSizeDp)
                else settings.copy(uniformIcons = false)
            )
        }
        if (settings.uniformIcons) {
            SliderRow("Усі іконки", settings.menuIconSizeDp, ICON_SIZES, fmtDp) { onChange(settings.copy(iconSizeDp = it, dockIconSizeDp = it, menuIconSizeDp = it)) }
        } else {
            SliderRow("Сітка", settings.menuIconSizeDp, ICON_SIZES, fmtDp) { onChange(settings.copy(menuIconSizeDp = it)) }
            SliderRow("Список", settings.iconSizeDp, ICON_SIZES, fmtDp) { onChange(settings.copy(iconSizeDp = it)) }
            SliderRow("Док", settings.dockIconSizeDp, ICON_SIZES, fmtDp) { onChange(settings.copy(dockIconSizeDp = it)) }
        }
        SliderRow("Підкладка під іконкою", settings.iconPlatePadDp, listOf(0, 2, 4, 6, 8, 10, 12, 16), fmtDp) { onChange(settings.copy(iconPlatePadDp = it)) }
    }
    SettingsGroup("Відступи") {
        SliderRow("У сітці по горизонталі", settings.gridGapHDp, listOf(0, 2, 4, 8, 12, 16, 24), fmtDp) { onChange(settings.copy(gridGapHDp = it)) }
        SliderRow("У сітці по вертикалі", settings.gridGapVDp, listOf(0, 4, 8, 12, 16, 20, 24, 32), fmtDp) { onChange(settings.copy(gridGapVDp = it)) }
        SliderRow("Між рядками списку", settings.listGapDp, listOf(0, 2, 4, 6, 8, 12), fmtDp) { onChange(settings.copy(listGapDp = it)) }
    }
    SettingsGroup("Док") {
        SliderRow("Відступ між іконками", settings.dockGapDp, listOf(0, 2, 4, 6, 10, 16, 24), fmtDp) { onChange(settings.copy(dockGapDp = it)) }
        SliderRow("Заокруглення", settings.dockCornerDp, listOf(0, 8, 16, 26, 34, 40), fmtDp) { onChange(settings.copy(dockCornerDp = it)) }
        SliderRow("Непрозорість", settings.dockOpacityPercent, listOf(0, 25, 50, 75, 100), fmtPercent) { onChange(settings.copy(dockOpacityPercent = it)) }
    }
}

/** Налаштування → Головний екран: що на ньому є і як він реагує на жести. */
@Composable
internal fun ColumnScope.HomePage(
    vm: AppListViewModel, settings: LauncherSettings, onChange: (LauncherSettings) -> Unit,
    floatingDockActive: Boolean, actions: SettingsActions
) {
    val ctx = LocalContext.current
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    var showHidden by remember { mutableStateOf(false) }

    SettingsGroup("Застосунки") {
        LinkRow("Застосунки в доку") { actions.openDockEditor() }
        LinkRow("Папки") { actions.openFolders() }
        LinkRow("Приховані", if (hidden.isEmpty()) "Немає" else "Приховано: ${hidden.size}") { showHidden = true }
        LinkRow("Плаваючий док", if (floatingDockActive) "Увімкнено, поверх інших застосунків" else "Вимкнено") { actions.openPage("home:dock") }
    }
    if (showHidden) HiddenAppsDialog(vm) { showHidden = false }

    SettingsGroup("Що показувати") {
        ChoiceRow("Годинник", listOf("classic" to "Звичайний", "flip" to "Табло", "strip" to "Стрічка", "dots" to "Точки"), settings.clockStyle) {
            onChange(settings.copy(clockStyle = it))
        }
        ToggleRow("Точкові цифри в ресурсах", settings.dotDigits, "Для віджета «Ресурси системи»") { onChange(settings.copy(dotDigits = it)) }
        ToggleRow("Рядок пошуку", settings.showSearchBar) { onChange(settings.copy(showSearchBar = it)) }
        ToggleRow("Кнопка недавніх", settings.showRecentButton) { onChange(settings.copy(showRecentButton = it)) }
        ToggleRow("Підказки", settings.proactiveHints, "Події, батарея та інше вчасно") { onChange(settings.copy(proactiveHints = it)) }
        ToggleRow("Погода", settings.showWeather) { onChange(settings.copy(showWeather = it)) }
        if (settings.showWeather) MoreSection("Місце й одиниці погоди") {
            ToggleRow("Визначати місце за GPS", settings.weatherUseGps) { onChange(settings.copy(weatherUseGps = it)) }
            FieldRow("Місто", settings.cityName, "Наприклад, Київ") { onChange(settings.copy(cityName = it)) }
            ChoiceRow("Температура", listOf("C" to "°C", "F" to "°F"), settings.weatherUnit) { onChange(settings.copy(weatherUnit = it)) }
        }
    }

    SettingsGroup("Жести на порожньому місці") {
        val gestures = remember {
            listOf(
                "none" to "Нічого", "notifications" to "Шторка сповіщень", "drawer" to "Усі застосунки", "search" to "Пошук",
                "voice" to "Голосовий чат", "lock" to "Заблокувати екран"
            ) + MacroStorage(ctx).get().map { "macro:${it.id}" to "${it.icon} ${it.name}" }
        }
        PickRow("Подвійний дотик", gestures, settings.gestureDoubleTap) { onChange(settings.copy(gestureDoubleTap = it)) }
        PickRow("Свайп вниз", gestures, settings.gestureSwipeDown) { onChange(settings.copy(gestureSwipeDown = it)) }
        PickRow("Свайп угору", gestures, settings.gestureSwipeUp) { onChange(settings.copy(gestureSwipeUp = it)) }
    }

    SettingsGroup("Режими") {
        ToggleRow("Для однієї руки", settings.oneHandMode, "Вміст опускається нижче") { onChange(settings.copy(oneHandMode = it)) }
        ToggleRow("Вночі лише годинник", settings.nightClockMode, "З 00:00 до 06:00") { onChange(settings.copy(nightClockMode = it)) }
    }
}

/** Головний екран → Плаваючий док. */
@Composable
internal fun ColumnScope.FloatingDockPage(
    settings: LauncherSettings, onChange: (LauncherSettings) -> Unit,
    active: Boolean, permissionGranted: Boolean, actions: SettingsActions
) {
    val sides = listOf("left" to "Зліва", "right" to "Справа")
    val heights = listOf(10, 25, 40, 50, 60, 75, 90)
    SettingsGroup {
        ToggleRow(
            "Плаваючий док", active,
            if (permissionGranted) "Риска біля краю екрана відкриває док у будь-якому застосунку" else "Спершу дозвольте показ поверх інших вікон"
        ) { if (permissionGranted) actions.toggleFloatingDock() else actions.requestOverlayPermission() }
    }
    if (!active) return
    SettingsGroup("Розташування") {
        ChoiceRow("Край", sides, settings.overlayPosition) { onChange(settings.copy(overlayPosition = it)) }
        SliderRow("Висота на екрані", settings.overlayOffsetYPercent, heights, fmtPercent) { onChange(settings.copy(overlayOffsetYPercent = it)) }
        SliderRow("Відступ від краю", settings.overlayEdgePaddingDp, listOf(0, 4, 8, 14, 20, 28, 40), fmtDp) { onChange(settings.copy(overlayEdgePaddingDp = it)) }
    }
    SettingsGroup("Вигляд") {
        SliderRow("Розмір іконок", settings.overlayIconSizeDp, listOf(28, 34, 40, 46, 52, 58, 64), fmtDp) { onChange(settings.copy(overlayIconSizeDp = it)) }
        SliderRow("Довжина риски", settings.overlayHandleLengthDp, listOf(60, 100, 140, 180, 220), fmtDp) { onChange(settings.copy(overlayHandleLengthDp = it)) }
        SliderRow("Помітність риски", settings.overlayHandleAlphaPercent, listOf(20, 35, 50, 65, 80, 100), fmtPercent) { onChange(settings.copy(overlayHandleAlphaPercent = it)) }
    }
    SettingsGroup("Коли ховати") {
        ToggleRow("Коли відкрита клавіатура", settings.overlayHideOnKeyboard, "Потрібні спеціальні можливості DynamicAI") { onChange(settings.copy(overlayHideOnKeyboard = it)) }
        ToggleRow("Коли телефон горизонтально", settings.overlayHideInLandscape, "Щоб не заважав відео та іграм") { onChange(settings.copy(overlayHideInLandscape = it)) }
        if (!settings.overlayHideInLandscape) {
            ChoiceRow("Край у горизонтальному режимі", sides, settings.overlayPositionLandscape) { onChange(settings.copy(overlayPositionLandscape = it)) }
            SliderRow("Висота в горизонтальному режимі", settings.overlayOffsetYPercentLandscape, heights, fmtPercent) { onChange(settings.copy(overlayOffsetYPercentLandscape = it)) }
        }
    }
}
