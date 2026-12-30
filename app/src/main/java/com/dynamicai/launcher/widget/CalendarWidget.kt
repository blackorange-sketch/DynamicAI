package com.dynamicai.launcher.widget

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.calendar.CalEvent
import com.dynamicai.launcher.calendar.CalendarRepo
import com.dynamicai.launcher.ui.LaunchedWhileStarted
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val UK = Locale("uk", "UA")
private const val DAYS = 7
private val HM = DateTimeFormatter.ofPattern("HH:mm")

/** Віджет «Календар»: хвиля зайнятості на сім днів, під нею події вибраного дня. */
@Composable
fun CalendarWidget(size: String, onLongPress: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val c = AppTheme.colors
    val zone = remember { ZoneId.systemDefault() }
    var allowed by remember { mutableStateOf(CalendarRepo.canRead(ctx)) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var sel by remember { mutableIntStateOf(0) }
    var events by remember { mutableStateOf<List<CalEvent>>(emptyList()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = CalendarRepo.canRead(ctx) }

    LaunchedWhileStarted(allowed) {
        allowed = CalendarRepo.canRead(ctx)
        if (!allowed) return@LaunchedWhileStarted
        // Перечитуємо, коли календар справді змінився, а не за таймером
        val changed = Channel<Unit>(Channel.CONFLATED).apply { trySend(Unit) }
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(self: Boolean) { changed.trySend(Unit) } }
        ctx.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, obs)
        try {
            for (x in changed) {
                val d = LocalDate.now()
                if (d != today) { today = d; sel = 0 }
                events = CalendarRepo.events(ctx, d, DAYS)
                delay(500)
            }
        } finally { ctx.contentResolver.unregisterContentObserver(obs) }
    }

    val byDay = remember(events, today) { List(DAYS) { i -> val d = today.plusDays(i.toLong()); events.filter { d in it.days(zone) } } }
    Column(modifier.widgetCard().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) }.padding(horizontal = 14.dp, vertical = 12.dp)) {
        val day = today.plusDays(sel.toLong())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when (sel) { 0 -> "Сьогодні"; 1 -> "Завтра"; else -> day.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, UK).replaceFirstChar { it.uppercase() } },
                    color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                )
                Text(day.format(DateTimeFormatter.ofPattern("d MMMM", UK)), color = c.textSecondary, fontSize = 12.sp)
            }
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(c.textPrimary.copy(alpha = 0.12f)).clickable {
                    val at = if (sel == 0) LocalDateTime.now().withMinute(0).withSecond(0).withNano(0).plusHours(1) else day.atTime(9, 0)
                    CalendarRepo.openNew(ctx, "", at, at.plusHours(1), false)
                }, contentAlignment = Alignment.Center
            ) { Text("+", color = c.textPrimary, fontSize = 18.sp) }
        }
        if (!allowed) {
            Text("Щоб показувати події, потрібен доступ до календаря", color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            Text("Надати доступ", color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { ask.launch(CalendarRepo.PERMS) }.padding(vertical = 10.dp))
            return@Column
        }
        BusyWave(byDay, today, sel) { sel = it }
        if (size == "small") return@Column
        Spacer(Modifier.height(6.dp))
        val max = when (size) { "large" -> 6; "full" -> 14; else -> 3 }
        AnimatedContent(
            sel, label = "calDay",
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(260)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(180)) { -it / 5 * dir } + fadeOut(tween(120)))
            }
        ) { i ->
            val nowMs = System.currentTimeMillis()
            // Сьогодні спершу те, що ще попереду
            val list = byDay.getOrElse(i) { emptyList() }.let { l -> if (i == 0) l.filter { it.allDay || it.end > nowMs } else l }
            Column(Modifier.fillMaxWidth()) {
                if (list.isEmpty()) Text(if (i == 0) "Більше нічого не заплановано" else "Вільний день", color = c.textMuted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                list.take(max).forEach { e -> EventRow(e, zone) { CalendarRepo.open(ctx, e) } }
                if (list.size > max) Text("Ще ${list.size - max}", color = c.textMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun EventRow(e: CalEvent, zone: ZoneId, onClick: () -> Unit) {
    val c = AppTheme.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(3.dp, 26.dp).clip(RoundedCornerShape(2.dp)).background(if (e.color != 0) Color(e.color or 0xFF000000.toInt()) else c.accent))
        Spacer(Modifier.width(10.dp))
        Text(if (e.allDay) "весь день" else Instant.ofEpochMilli(e.begin).atZone(zone).format(HM), color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.width(64.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = c.textPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (e.place.isNotBlank()) Text(e.place, color = c.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Крива: що вища, то більше зайнятих годин. Світна позначка переїжджає на вибраний день. */
@Composable
private fun BusyWave(byDay: List<List<CalEvent>>, today: LocalDate, sel: Int, onSelect: (Int) -> Unit) {
    val c = AppTheme.colors
    val load = byDay.map { l -> (l.sumOf { if (it.allDay) 60L else ((it.end - it.begin) / 60_000L).coerceIn(30L, 480L) } / 480f).coerceAtMost(1f) }
    val heights = load.map { animateFloatAsState(it, tween(600), label = "busy") }
    val pos = animateFloatAsState(sel.toFloat(), spring(dampingRatio = 0.72f, stiffness = 320f), label = "busyPos")
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).drawBehind {
            val w = this.size.width / byDay.size
            val top = 10.dp.toPx(); val base = 46.dp.toPx()
            fun y(i: Int) = base - (base - top) * heights[i.coerceIn(0, heights.lastIndex)].value
            fun x(i: Int) = w * (i + 0.5f)
            val line = Path().apply {
                moveTo(0f, y(0)); lineTo(x(0), y(0))
                for (i in 0 until byDay.lastIndex) { val mx = (x(i) + x(i + 1)) / 2; cubicTo(mx, y(i), mx, y(i + 1), x(i + 1), y(i + 1)) }
                lineTo(this@drawBehind.size.width, y(byDay.lastIndex))
            }
            val fill = Path().apply { addPath(line); lineTo(this@drawBehind.size.width, base + 4.dp.toPx()); lineTo(0f, base + 4.dp.toPx()); close() }
            drawPath(fill, Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.30f), Color.Transparent), top, base + 4.dp.toPx()))
            drawPath(line, c.accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            // Позначка: висота між двома сусідніми днями — за тією ж кривою, що й лінія
            val p = pos.value.coerceIn(0f, byDay.lastIndex.toFloat())
            val i0 = p.toInt(); val t = p - i0; val k = t * t * (3 - 2 * t)
            val px = w * (p + 0.5f); val py = y(i0) + (y(i0 + 1) - y(i0)) * k
            val pw = w * 0.86f
            drawRoundRect(c.textPrimary.copy(alpha = 0.10f), Offset(px - pw / 2, base + 6.dp.toPx()), Size(pw, this.size.height - base - 6.dp.toPx()), CornerRadius(12.dp.toPx()))
            drawLine(c.accent.copy(alpha = 0.4f), Offset(px, py), Offset(px, base + 6.dp.toPx()), 1.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.5f), Color.Transparent), Offset(px, py), 12.dp.toPx()), 12.dp.toPx(), Offset(px, py))
            drawCircle(Color.White, 3.5.dp.toPx(), Offset(px, py))
        }
    ) {
        byDay.forEachIndexed { i, _ ->
            val d = today.plusDays(i.toLong())
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onSelect(i) }.padding(top = 56.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, UK), color = c.textMuted, fontSize = 10.sp)
                Text(d.dayOfMonth.toString(), color = if (i == sel) c.textPrimary else c.textSecondary, fontSize = 14.sp, fontWeight = if (i == sel) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
