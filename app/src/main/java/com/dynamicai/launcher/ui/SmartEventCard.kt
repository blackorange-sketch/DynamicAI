package com.dynamicai.launcher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.alarm.Reminders
import com.dynamicai.launcher.calendar.CalEvent
import com.dynamicai.launcher.calendar.CalendarRepo
import com.dynamicai.launcher.suggestion.EventSpan
import com.dynamicai.launcher.suggestion.ParsedEvent
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val UK = Locale("uk", "UA")

/** Підсвічує дату, час і людину просто в полі вводу. Текст не змінюється, тож курсор не стрибає. */
@Composable
internal fun rememberEventHighlight(spans: List<EventSpan>): VisualTransformation {
    val c = AppTheme.colors
    return remember(spans, c) {
        if (spans.isEmpty()) VisualTransformation.None else VisualTransformation { src ->
            TransformedText(buildAnnotatedString {
                append(src)
                spans.forEach { s ->
                    // Поки розбір наздоганяє введення, мітка може вийти за край рядка
                    if (s.end <= src.length) {
                        val col = when (s.kind) { EventSpan.Kind.DATE -> c.accent; EventSpan.Kind.TIME -> c.warning; EventSpan.Kind.PERSON -> c.success }
                        addStyle(SpanStyle(background = col.copy(alpha = 0.26f), fontWeight = FontWeight.Medium), s.start, s.end)
                    }
                }
            }, OffsetMapping.Identity)
        }
    }
}

internal fun eventWhen(e: ParsedEvent): String {
    val today = LocalDate.now(); val d = e.start.toLocalDate()
    val day = when (d) {
        today -> "сьогодні"; today.plusDays(1) -> "завтра"
        else -> e.start.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE, d MMM" else "EEE, d MMM yyyy", UK))
    }
    val hm = DateTimeFormatter.ofPattern("HH:mm")
    return if (e.allDay) "$day, весь день" else if (e.reminder) "$day о ${e.start.format(hm)}" else "$day, ${e.start.format(hm)}–${e.end.format(hm)}"
}

/** Дія картки, доступна й з клавіші «Пошук». */
internal class EventCardState { var submit: (() -> Unit)? = null }

/** Картка під пошуком: що саме буде додано, чи вільний цей час, і дві дії. */
@Composable
internal fun SmartEventCard(event: ParsedEvent, state: EventCardState, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = AppTheme.colors
    var added by remember(event.title, event.start) { mutableStateOf<String?>(null) }
    var undo by remember(event.title, event.start) { mutableStateOf<(suspend () -> Unit)?>(null) }
    val day = event.start.toLocalDate()
    var canRead by remember { mutableStateOf(CalendarRepo.canRead(ctx)) }
    val busy by produceState<List<CalEvent>>(emptyList(), day, canRead) { value = CalendarRepo.events(ctx, day, 1).filter { !it.allDay } }

    fun save() = scope.launch {
        val id = CalendarRepo.insert(ctx, event.title, event.start, event.end, event.allDay)
        if (id != null) { undo = { CalendarRepo.delete(ctx, id) }; added = "Додано в календар" }
        else { CalendarRepo.openNew(ctx, event.title, event.start, event.end, event.allDay); onDone() }   // без дозволу — форма календаря
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { canRead = CalendarRepo.canRead(ctx); save() }
    val toCalendar: () -> Unit = { if (added == null) { if (CalendarRepo.canWrite(ctx)) save() else ask.launch(CalendarRepo.PERMS) } }
    val toReminder: () -> Unit = {
        if (added == null) {
            val at = event.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (at <= System.currentTimeMillis()) added = "Цей час уже минув"
            else { val id = Reminders.schedule(ctx, event.title, at); undo = { Reminders.cancel(ctx, id) }; added = "Нагадаю" }
        }
    }
    SideEffect { state.submit = if (event.reminder) toReminder else toCalendar }
    DisposableEffect(Unit) { onDispose { state.submit = null } }
    LaunchedEffect(added) { if (added != null && undo != null) { delay(3_500); onDone() } }

    Column(
        modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(22.dp))
            .background(c.glassBackground).padding(14.dp)
    ) {
        Text(event.title, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(eventWhen(event), color = c.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        val clash = if (event.allDay || event.reminder) null else {
            val z = ZoneId.systemDefault(); val a = event.start.atZone(z).toInstant().toEpochMilli(); val b = event.end.atZone(z).toInstant().toEpochMilli()
            busy.firstOrNull { it.begin < b && it.end > a }
        }
        if (!event.allDay && !event.reminder && canRead) {
            DayStrip(busy, event, if (clash != null) c.warning else c.success)
            if (clash != null) Text("У цей час: ${clash.title}", color = c.warning, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val done = added
            if (done == null) {
                Action("У календар", !event.reminder, toCalendar)
                Action("Нагадати", event.reminder, toReminder)
            } else {
                Text((if (undo != null) "✓ " else "") + done, color = if (undo != null) c.success else c.warning, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(vertical = 9.dp))
                undo?.let { u -> Action("Скасувати", false) { undo = null; scope.launch { u(); added = null } } }
            }
        }
    }
}

@Composable
private fun Action(label: String, main: Boolean, onClick: () -> Unit) {
    val c = AppTheme.colors
    Box(Modifier.clip(RoundedCornerShape(50)).background(if (main) c.accent.copy(alpha = 0.5f) else c.textPrimary.copy(alpha = 0.10f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Смужка дня з 7:00 до 23:00: зайнятий час і місце нової події. */
@Composable
private fun DayStrip(busy: List<CalEvent>, event: ParsedEvent, mark: Color) {
    val c = AppTheme.colors
    val z = ZoneId.systemDefault()
    val start = event.start.toLocalDate().atTime(7, 0).atZone(z).toInstant().toEpochMilli()
    val span = 16 * 3_600_000f
    fun f(ms: Long) = ((ms - start) / span).coerceIn(0f, 1f)
    fun ms(t: LocalDateTime) = t.atZone(z).toInstant().toEpochMilli()
    Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(22.dp)) {
        val r = CornerRadius(6.dp.toPx())
        drawRoundRect(c.textPrimary.copy(alpha = 0.07f), size = size, cornerRadius = r)
        for (h in 1..15) { val x = size.width * h / 16f; drawLine(c.textPrimary.copy(alpha = if ((h + 7) % 6 == 0) 0.22f else 0.07f), Offset(x, 0f), Offset(x, size.height), 1f) }
        fun block(a: Float, b: Float, col: Color) { if (b > a) drawRoundRect(col, Offset(a * size.width, 2.dp.toPx()), Size(((b - a) * size.width).coerceAtLeast(3.dp.toPx()), size.height - 4.dp.toPx()), r) }
        busy.forEach { block(f(it.begin), f(it.end), c.textPrimary.copy(alpha = 0.28f)) }
        block(f(ms(event.start)), f(ms(event.end)), mark.copy(alpha = 0.75f))
    }
}
