package com.dynamicai.launcher.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.dynamicai.launcher.Edition
import com.dynamicai.launcher.accessibility.AppAutomationService
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.morning.MorningBriefingService
import com.dynamicai.launcher.morning.WakeUpDetector
import com.dynamicai.launcher.overlay.FloatingOrbService
import com.dynamicai.launcher.ui.theme.AppTheme

private val SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

/** Налаштування → Асистент: персонаж, відповіді, озвучення, брифінг. */
@Composable
internal fun ColumnScope.AssistantPage(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    val ctx = LocalContext.current

    SettingsGroup("Персонаж на екрані") {
        val prefs = remember { ctx.getSharedPreferences("floating_orb", Context.MODE_PRIVATE) }
        var enabled by remember { mutableStateOf(prefs.getBoolean("enabled", false)) }
        var style by remember { mutableStateOf(prefs.getString("style", "island") ?: "island") }
        val service = Intent(ctx, FloatingOrbService::class.java)
        ToggleRow("Показувати персонажа", enabled, "Дотик відкриває панель або чат, утримування — голос") { on ->
            if (on && !Settings.canDrawOverlays(ctx)) {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                return@ToggleRow
            }
            if (on) ctx.startForegroundService(service) else ctx.stopService(service)
            enabled = on
            prefs.edit().putBoolean("enabled", on).apply()
        }
        if (enabled) {
            ChoiceRow("Де він живе", listOf("island" to "Острів угорі", "floating" to "Плаває екраном"), style) {
                style = it
                prefs.edit().putString("style", it).apply()
                // Перезапуск сервісу, щоб вікно перебудувалось
                ctx.stopService(service)
                ctx.startForegroundService(service)
            }
            if (style == "island" && !AppAutomationService.isEnabled()) {
                NoteText("Щоб острів став біля камери, увімкніть DynamicAI у спеціальних можливостях. Поки що він стоїть під рядком стану.", AppTheme.colors.warning)
                LinkRow("Відкрити спеціальні можливості") {
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    SettingsGroup("Відповіді") {
        ChoiceRow("Мова", listOf("uk" to "Українська", "auto" to "Як у питанні", "en" to "English"), settings.answerLanguage) {
            onChange(settings.copy(answerLanguage = it))
        }
        ChoiceRow("Довжина", listOf("short" to "Коротко", "normal" to "Звичайно"), settings.answerStyle) {
            onChange(settings.copy(answerStyle = it))
        }
        ToggleRow("Шукати в інтернеті", settings.autoSearch, "Для питань про світ: Вікіпедія та веб") {
            onChange(settings.copy(autoSearch = it))
        }
        MoreSection {
            ToggleRow("Прості команди без моделі", settings.fastCommands, "Ліхтарик, застосунки, будильник виконуються миттєво") {
                onChange(settings.copy(fastCommands = it))
            }
            if (!Edition.CLOUD_ONLY) {
                ToggleRow("Розуміти складні команди моделлю", settings.useLlm) { onChange(settings.copy(useLlm = it)) }
            }
            ToggleRow("Режим агента в голосовому чаті", settings.useAgent, "Може виконувати кілька дій поспіль, але відповідає повільніше") {
                onChange(settings.copy(useAgent = it))
            }
        }
    }

    SettingsGroup("Озвучення") {
        ToggleRow("Читати відповіді вголос", settings.useTts) { onChange(settings.copy(useTts = it)) }
        if (settings.useTts) {
            SliderRow("Швидкість", settings.ttsSpeed, SPEEDS, { "%.2f×".format(it) }) { onChange(settings.copy(ttsSpeed = it)) }
            SliderRow("Тон", settings.ttsPitch, SPEEDS, { "%.2f×".format(it) }) { onChange(settings.copy(ttsPitch = it)) }
            LinkRow("Вибрати голос", "Системні налаштування озвучення") {
                try { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
            }
        }
    }

    SettingsGroup("Ранковий брифінг") {
        val detector = remember { WakeUpDetector(ctx) }
        var morning by remember { mutableStateOf(detector.isEnabled()) }
        val wake = remember { detector.getAverageWakeHour() to detector.getAverageWakeMinute() }
        ToggleRow(
            "Розповідати про день уранці", morning,
            if (wake.first >= 0) "Зазвичай ви прокидаєтесь о %02d:%02d".format(wake.first, wake.second)
            else "Час пробудження визначиться за кілька днів"
        ) { morning = it; detector.setEnabled(it) }
        if (morning) LinkRow("Прослухати зараз", arrow = false) { MorningBriefingService.start(ctx) }
    }
}
