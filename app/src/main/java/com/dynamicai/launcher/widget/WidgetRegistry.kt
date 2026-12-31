package com.dynamicai.launcher.widget

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.data.WeatherState
import com.dynamicai.launcher.note.Note
import com.dynamicai.launcher.note.NoteItem
import com.dynamicai.launcher.note.NotesStorage
import com.dynamicai.launcher.ui.HomeWidget
import com.dynamicai.launcher.ui.NotesWidget

data class WidgetType(
    val id: String,
    val label: String,
    val icon: String
)

object WidgetRegistry {

    val available = listOf(
        WidgetType("weather_clock", "Погода та годинник", "🌤️"),
        WidgetType("calendar", "Календар", "📅"),
        WidgetType("timer", "Таймер і фокус", "⏱️"),
        WidgetType("battery", "Батарея", "🔋"),
        WidgetType("notes", "Нотатки", "📝"),
        WidgetType("music", "Музичний плеєр", "🎵"),
        WidgetType("macro_tiles", "Макроси (плитки)", "⚡"),
        WidgetType("smart_actions", "Розумні пропозиції", "✨"),
        WidgetType("focus", "Режими фокусу", "🎯"),
        WidgetType("notif_digest", "Підсумок сповіщень", "🔔"),
        WidgetType("system", "Ресурси системи", "📊"),
        WidgetType("tgchats", "Чати Telegram", "✈️"),
        WidgetType("quick_actions", "Швидкі дії", "🔧"),
        WidgetType("news", "Новини (Google News)", "📰")
    )

    fun labelFor(type: String): String =
        available.find { it.id == type }?.label ?: if (AppWidgetHolder.idOf(type) != null) "Віджет програми" else type

    fun iconFor(type: String): String =
        available.find { it.id == type }?.icon ?: if (AppWidgetHolder.idOf(type) != null) "📱" else "📦"
}

@Composable
fun RenderPlacedWidget(
    widget: PlacedWidget,
    weather: WeatherState,
    showWeather: Boolean,
    notes: List<Note>,
    notesStorage: NotesStorage,
    onWeatherTap: () -> Unit,
    onSettingsLongPress: () -> Unit,
    onNotesToggle: (String) -> Unit,
    onNotesDelete: (String) -> Unit,
    onNotesAdd: (String) -> Unit,
    onOpenAllNotes: () -> Unit,
    onNotesToggleItem: (String, Int) -> Unit = { _, _ -> },
    onNotesAddVoice: (String, List<NoteItem>) -> Unit = { _, _ -> },
    onWidgetLongPress: () -> Unit = {},
    onOpenMacros: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sizeModifier = when (widget.size) {
        "small" -> modifier.fillMaxWidth().heightIn(max = 140.dp).padding(bottom = 6.dp)
        "large" -> modifier.fillMaxWidth().heightIn(min = 280.dp, max = 400.dp).padding(bottom = 10.dp)
        "full" -> modifier.fillMaxSize().padding(bottom = 0.dp)
        else -> modifier.fillMaxWidth().padding(bottom = 8.dp)
    }
    
    when (widget.type) {
        "weather_clock" -> {
            HomeWidget(
                modifier = sizeModifier,
                onSettingsLongPress = onSettingsLongPress,
                weather = weather,
                showWeather = showWeather,
                onWeatherTap = onWeatherTap
            )
        }
        "notes" -> {
            NotesWidget(
                notes = notes,
                onToggle = onNotesToggle,
                onDelete = onNotesDelete,
                onAdd = onNotesAdd,
                onOpenAll = onOpenAllNotes,
                onToggleItem = onNotesToggleItem,
                onAddVoice = onNotesAddVoice,
                expanded = widget.size == "full",
                modifier = sizeModifier
            )
        }
        "calendar" -> CalendarWidget(widget.size, onWidgetLongPress, sizeModifier)
        "battery" -> BatteryWidget(onWidgetLongPress, sizeModifier)
        "timer" -> TimerWidget(onWidgetLongPress, sizeModifier)
        "music" -> {
            MusicWidget(size = widget.size, modifier = sizeModifier)
        }
        "macro_tiles" -> MacroTilesWidget(widget.size, onWidgetLongPress, onOpenMacros, sizeModifier)
        "smart_actions" -> SmartActionsWidget(widget.size, onWidgetLongPress, onOpenVoice, sizeModifier)
        "focus" -> FocusWidget(onWidgetLongPress, sizeModifier)
        "notif_digest" -> NotificationDigestWidget(onWidgetLongPress, sizeModifier)
        "system" -> SystemWidget(widget.size, onWidgetLongPress, sizeModifier)
        "tgchats" -> TgChatsWidget(widget.size, onWidgetLongPress, sizeModifier)
        "quick_actions" -> QuickActionsWidget(widget.size, onWidgetLongPress, sizeModifier)
        "news" -> NewsWidget(widget.size, onWidgetLongPress, sizeModifier)
        // Віджет іншої програми: тип "appwidget:<номер>"
        else -> AppWidgetHolder.idOf(widget.type)?.let { SystemAppWidget(it, widget.size, onWidgetLongPress, sizeModifier) }
    }
}
