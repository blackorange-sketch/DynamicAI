package com.dynamicai.launcher.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

data class CalEvent(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val color: Int, val place: String) {
    /** Дні, які займає подія. У подій на весь день час зберігається в UTC. */
    fun days(zone: ZoneId): ClosedRange<LocalDate> {
        val z = if (allDay) ZoneOffset.UTC else zone
        val a = Instant.ofEpochMilli(begin).atZone(z).toLocalDate()
        val b = Instant.ofEpochMilli((end - 1).coerceAtLeast(begin)).atZone(z).toLocalDate()
        return a..b
    }
}

object CalendarRepo {
    val PERMS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    private fun has(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun canRead(ctx: Context) = has(ctx, Manifest.permission.READ_CALENDAR)
    fun canWrite(ctx: Context) = canRead(ctx) && has(ctx, Manifest.permission.WRITE_CALENDAR)

    suspend fun events(ctx: Context, from: LocalDate, days: Int): List<CalEvent> = withContext(Dispatchers.IO) {
        if (!canRead(ctx)) return@withContext emptyList()
        val zone = ZoneId.systemDefault()
        // Запас у добу з обох боків: події на весь день лежать у UTC
        val a = from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val b = from.plusDays(days + 1L).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath(a.toString()).appendPath(b.toString()).build()
        val out = ArrayList<CalEvent>()
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.EVENT_LOCATION
                ),
                "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c ->
                while (c.moveToNext()) out += CalEvent(
                    c.getLong(0), c.getString(1)?.takeIf { it.isNotBlank() } ?: "Подія", c.getLong(2), c.getLong(3), c.getInt(4) != 0, c.getInt(5), c.getString(6).orEmpty()
                )
            }
        } catch (_: Throwable) {}
        val last = from.plusDays(days - 1L)
        out.filter { val d = it.days(zone); d.start <= last && d.endInclusive >= from }
    }

    /** Календар для нових подій: основний серед тих, куди можна писати. */
    private fun writableCalendar(ctx: Context): Long? = try {
        ctx.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1",
            null, "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC"
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }
    } catch (_: Throwable) { null }

    /** Додає подію; null — не вдалося (немає дозволу або календаря для запису). */
    suspend fun insert(ctx: Context, title: String, start: LocalDateTime, end: LocalDateTime, allDay: Boolean): Long? = withContext(Dispatchers.IO) {
        if (!canWrite(ctx)) return@withContext null
        val cal = writableCalendar(ctx) ?: return@withContext null
        val (a, b) = span(start, end, allDay)
        try {
            val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, cal)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, a); put(CalendarContract.Events.DTEND, b)
                put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
                put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else ZoneId.systemDefault().id)
                put(CalendarContract.Events.HAS_ALARM, if (allDay) 0 else 1)
            }) ?: return@withContext null
            val id = ContentUris.parseId(uri)
            if (!allDay) try {
                ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, id); put(CalendarContract.Reminders.MINUTES, 15)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                })
            } catch (_: Throwable) {}
            id
        } catch (_: Throwable) { null }
    }

    suspend fun delete(ctx: Context, id: Long) = withContext(Dispatchers.IO) {
        try { ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null) } catch (_: Throwable) { 0 }
    }

    private fun span(start: LocalDateTime, end: LocalDateTime, allDay: Boolean): Pair<Long, Long> =
        if (allDay) start.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli().let { it to it + 86_400_000L }
        else ZoneId.systemDefault().let { z -> start.atZone(z).toInstant().toEpochMilli() to end.atZone(z).toInstant().toEpochMilli() }

    private fun go(ctx: Context, i: Intent) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {} }

    /** Форма нової події в застосунку календаря. */
    fun openNew(ctx: Context, title: String, start: LocalDateTime, end: LocalDateTime, allDay: Boolean) {
        val (a, b) = span(start, end, allDay)
        go(ctx, Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, b)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay))
    }

    fun open(ctx: Context, e: CalEvent) = go(
        ctx, Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
    )
}
