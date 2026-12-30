package com.dynamicai.launcher.timer

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.dynamicai.launcher.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TimerMode { TIMER, FOCUS, STOPWATCH }

/**
 * [anchor]: для відліку — момент закінчення, для секундоміра — момент старту (System.currentTimeMillis).
 * На паузі важить лише [held]: скільки лишилося (або вже натікало).
 */
data class TimerState(
    val mode: TimerMode = TimerMode.TIMER,
    val running: Boolean = false,
    val anchor: Long = 0L,
    val held: Long = 0L,
    val total: Long = 0L
) {
    val active: Boolean get() = running || held > 0L
    fun value(now: Long): Long = when {
        !running -> held
        mode == TimerMode.STOPWATCH -> (now - anchor).coerceAtLeast(0)
        else -> (anchor - now).coerceAtLeast(0)
    }
}

/**
 * Таймер, фокус і секундомір лаунчера. Відлік тримає система (AlarmManager і хронометр сповіщення),
 * тож власного сервісу немає і в фоні нічого не працює. В острів потрапляє через те саме сповіщення.
 */
object FocusTimer {
    private const val LIVE = "timer_live"
    private const val DONE = "timer_done"
    private const val ID_LIVE = 7311
    private const val ID_DONE = 7312

    private val _state = MutableStateFlow(TimerState())
    val state: StateFlow<TimerState> = _state.asStateFlow()
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("focus_timer", Context.MODE_PRIVATE)

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(ctx)
        val s = TimerState(
            mode = TimerMode.entries.getOrElse(p.getInt("mode", 0)) { TimerMode.TIMER },
            running = p.getBoolean("running", false), anchor = p.getLong("anchor", 0), held = p.getLong("held", 0), total = p.getLong("total", 0)
        )
        // Час вийшов, поки процес не жив (сигнал уже дав AlarmManager)
        _state.value = if (s.running && s.mode != TimerMode.STOPWATCH && s.anchor <= System.currentTimeMillis()) TimerState(s.mode) else s
    }

    private fun save(ctx: Context, s: TimerState) {
        _state.value = s
        prefs(ctx).edit().putInt("mode", s.mode.ordinal).putBoolean("running", s.running).putLong("anchor", s.anchor)
            .putLong("held", s.held).putLong("total", s.total).apply()
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmIntent(ctx))
        if (s.running && s.mode != TimerMode.STOPWATCH) {
            try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.anchor, alarmIntent(ctx)) }
            catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.anchor, alarmIntent(ctx)) }
        }
        showLive(ctx, s)
    }

    fun start(ctx: Context, mode: TimerMode, totalMs: Long = 0L) {
        load(ctx)
        val now = System.currentTimeMillis()
        nm(ctx).cancel(ID_DONE)
        save(ctx, if (mode == TimerMode.STOPWATCH) TimerState(mode, true, now) else TimerState(mode, true, now + totalMs, 0, totalMs))
    }

    fun pause(ctx: Context) {
        val s = _state.value
        if (s.running) save(ctx, s.copy(running = false, held = s.value(System.currentTimeMillis()).coerceAtLeast(1L)))
    }

    fun resume(ctx: Context) {
        val s = _state.value; val now = System.currentTimeMillis()
        if (!s.running && s.held > 0) save(ctx, s.copy(running = true, held = 0, anchor = if (s.mode == TimerMode.STOPWATCH) now - s.held else now + s.held))
    }

    fun reset(ctx: Context) = save(ctx, TimerState(_state.value.mode))

    internal fun finish(ctx: Context) {
        load(ctx)
        val mode = _state.value.mode
        save(ctx, TimerState(mode))
        channels(ctx)
        val n = NotificationCompat.Builder(ctx, DONE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (mode == TimerMode.FOCUS) "Фокус завершено" else "Час вийшов")
            .setContentText(if (mode == TimerMode.FOCUS) "Можна зробити перерву" else "Торкніться, щоб вимкнути сигнал")
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true).setTimeoutAfter(60_000L).setContentIntent(openApp(ctx)).build()
        n.flags = n.flags or Notification.FLAG_INSISTENT   // сигнал повторюється, поки не торкнуться (не довше хвилини)
        nm(ctx).notify(ID_DONE, n)
    }

    private fun showLive(ctx: Context, s: TimerState) {
        if (!s.running) { nm(ctx).cancel(ID_LIVE); return }
        channels(ctx)
        val stopwatch = s.mode == TimerMode.STOPWATCH
        nm(ctx).notify(
            ID_LIVE, NotificationCompat.Builder(ctx, LIVE)
                .setSmallIcon(android.R.drawable.ic_menu_recent_history)
                .setContentTitle(when (s.mode) { TimerMode.TIMER -> "Таймер"; TimerMode.FOCUS -> "Фокус"; TimerMode.STOPWATCH -> "Секундомір" })
                .setOngoing(true).setSilent(true).setShowWhen(true).setWhen(s.anchor)
                .setUsesChronometer(true).setChronometerCountDown(!stopwatch)
                .setContentIntent(openApp(ctx)).build()
        )
    }

    private fun nm(ctx: Context) = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun channels(ctx: Context) {
        val m = nm(ctx)
        if (m.getNotificationChannel(LIVE) == null) m.createNotificationChannel(NotificationChannel(LIVE, "Таймер: відлік", NotificationManager.IMPORTANCE_LOW))
        if (m.getNotificationChannel(DONE) == null) m.createNotificationChannel(
            NotificationChannel(DONE, "Таймер: сигнал", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
            }
        )
    }

    private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private fun alarmIntent(ctx: Context) = PendingIntent.getBroadcast(ctx, ID_LIVE, Intent(ctx, TimerReceiver::class.java), PI_FLAGS)
    private fun openApp(ctx: Context) = PendingIntent.getActivity(ctx, ID_LIVE, Intent(ctx, MainActivity::class.java), PI_FLAGS)
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = FocusTimer.finish(context.applicationContext)
}
