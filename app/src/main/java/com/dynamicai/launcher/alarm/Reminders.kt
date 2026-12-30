package com.dynamicai.launcher.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Нагадування на точний момент (той самий приймач, що й у команди «нагадай через…»). */
object Reminders {
    private fun pending(ctx: Context, id: Int, text: String) = PendingIntent.getBroadcast(
        ctx, id, Intent(ctx, ReminderReceiver::class.java).putExtra("text", text).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun am(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /** Повертає номер нагадування — ним його можна скасувати. */
    fun schedule(ctx: Context, text: String, at: Long): Int {
        val id = (at / 1000 * 31 + text.hashCode()).toInt() and 0x7fffffff
        try { am(ctx).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx, id, text)) }
        catch (_: SecurityException) { am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx, id, text)) }
        return id
    }

    fun cancel(ctx: Context, id: Int) = am(ctx).cancel(pending(ctx, id, ""))
}
