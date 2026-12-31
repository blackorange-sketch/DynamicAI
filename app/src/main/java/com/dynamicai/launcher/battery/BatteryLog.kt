package com.dynamicai.launcher.battery

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import com.dynamicai.launcher.MainActivity
import com.dynamicai.launcher.battery.BatteryMath.Sample
import com.dynamicai.launcher.macro.TriggerPermissions
import com.dynamicai.launcher.system.ShizukuManager
import com.dynamicai.launcher.system.SystemStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Записує заміри батареї. Нічого не опитує й не будить телефон: лише слухає повідомлення системи,
 * які вона й так розсилає, поки телефон не спить. Програми й підсумки рахуються, коли відкрито сторінку.
 */
object BatteryLog {
    private const val LIMIT_ID = 7801
    private const val HEAT_ID = 7802
    /** 45 °C, у десятих градуса. */
    private const val HOT = 450
    private const val KEEP = 7 * 24 * 3600_000L
    private lateinit var app: Context
    private var samples: ArrayList<Sample>? = null
    private var last: Sample? = null
    private val file get() = File(app.filesDir, "battery_log.csv")
    private val prefs by lazy { app.getSharedPreferences("battery", Context.MODE_PRIVATE) }
    private val bm by lazy { app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager }

    /** Змінюється з кожним новим заміром. */
    val version = MutableStateFlow(0)

    fun start(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        val h = Handler(HandlerThread("battery", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }.looper)
        val f = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { try { onEvent(i) } catch (_: Throwable) {} }
        }, f, null, h)
    }

    private fun onEvent(i: Intent) {
        val s = (if (i.action == Intent.ACTION_BATTERY_CHANGED) read(i) else read()) ?: return
        try { alerts(s) } catch (_: Throwable) {}
        val p = last
        val due = p == null || i.action != Intent.ACTION_BATTERY_CHANGED || s.pct != p.pct || s.plugged != p.plugged ||
            s.t - p.t >= (if (s.plugged) 20_000L else if (s.screen) 60_000L else 300_000L)
        if (!due) return
        last = s
        synchronized(this) {
            // Поки сторінку не відкривали, старі заміри в пам'яті не тримаємо
            samples?.add(s)
            file.appendText(s.line() + "\n")
            if (file.length() > 900_000L) trim()
        }
        version.value++
    }

    // ── Сповіщення ──
    /** Відсоток, на якому нагадати зняти із зарядки; 0 — не нагадувати. */
    var limit: Int
        get() = prefs.getInt("limit", 80)
        set(v) { prefs.edit().putInt("limit", v).putBoolean("limit_told", false).apply() }
    var heatAlert: Boolean
        get() = prefs.getBoolean("heat", true)
        set(v) { prefs.edit().putBoolean("heat", v).putBoolean("heat_told", false).apply() }

    /** Кожне сповіщення приходить один раз: наступне — після нового заряджання або коли батарея охолоне. */
    private fun alerts(s: Sample) {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val told = prefs.getBoolean("limit_told", false)
        if (!s.plugged) { if (told) { prefs.edit().putBoolean("limit_told", false).apply(); nm.cancel(LIMIT_ID) } }
        else if (limit > 0 && s.pct >= limit && !told) {
            prefs.edit().putBoolean("limit_told", true).apply()
            notify(nm, LIMIT_ID, if (s.pct >= 100) "Батарея заряджена" else "Заряд ${s.pct}%", if (limit < 100) "Можна знімати із зарядки: так батарея довше проживе." else "Можна знімати із зарядки.")
        }
        val hot = prefs.getBoolean("heat_told", false)
        if (s.temp < 420) { if (hot) { prefs.edit().putBoolean("heat_told", false).apply(); nm.cancel(HEAT_ID) } }
        else if (heatAlert && s.temp >= HOT && !hot) {
            prefs.edit().putBoolean("heat_told", true).apply()
            notify(nm, HEAT_ID, "Батарея гаряча: ${s.temp / 10} °C", if (s.plugged) "Зніміть чохол або від'єднайте зарядку, поки охолоне." else "Дайте телефону відпочити: закрийте гру або навігацію.")
        }
    }

    private fun notify(nm: NotificationManager, id: Int, title: String, text: String) {
        if (nm.getNotificationChannel("battery") == null) nm.createNotificationChannel(NotificationChannel("battery", "Батарея", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(id, Notification.Builder(app, "battery").setSmallIcon(android.R.drawable.ic_lock_idle_charging).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
    }

    private fun trim() {
        val from = System.currentTimeMillis() - KEEP
        val l = file.readLines().mapNotNull(BatteryMath::parse).filter { it.t >= from }.let { if (it.size > 9000) it.takeLast(9000) else it }
        val tmp = File(app.filesDir, "battery_log.tmp")
        tmp.writeText(l.joinToString("") { it.line() + "\n" })
        tmp.renameTo(file)
        if (samples != null) samples = ArrayList(l)
    }

    fun all(): List<Sample> = synchronized(this) {
        val l = samples ?: ArrayList((if (file.exists()) file.readLines() else emptyList()).mapNotNull(BatteryMath::parse)).also { samples = it }
        // Годинник могли перевести назад
        ArrayList(l).apply { if (zipWithNext().any { (a, b) -> b.t < a.t }) sortBy { it.t } }
    }
    fun release() = synchronized(this) { samples = null }

    /** Замір просто зараз. */
    fun read(known: Intent? = null): Sample? {
        val b = known ?: app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); if (level < 0) return null
        val plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val screen = (app.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val uah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).let { if (it <= 0) -1 else if (it < 20_000) it * 1000 else it }
        return Sample(System.currentTimeMillis(), uah, level * 100 / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1),
            current(plugged, screen, b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)),
            b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0).let { if (it in 1..20) it * 1000 else it }, b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0), plugged, screen)
    }

    /** Виробники по-різному вказують і одиниці (мкА чи мА), і знак. Запам'ятовуємо, як робить цей телефон. */
    private fun current(plugged: Boolean, screen: Boolean, status: Int): Int {
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (raw == Int.MIN_VALUE || raw == 0) return 0
        if (abs(raw) >= 20_000 && !prefs.getBoolean("micro", false)) prefs.edit().putBoolean("micro", true).apply()
        val ma = if (abs(raw) >= 20_000 || prefs.getBoolean("micro", false) || !screen) raw / 1000 else raw
        val sign = if (ma < 0) -1 else 1
        if (!plugged) {
            if (abs(ma) > 40 && prefs.getInt("out_sign", 0) != sign) prefs.edit().putInt("out_sign", sign).apply()
            return -abs(ma)
        }
        val out = prefs.getInt("out_sign", 0)
        return if (out != 0) (if (sign == out) -abs(ma) else abs(ma)) else if (status == BatteryManager.BATTERY_STATUS_DISCHARGING) -abs(ma) else abs(ma)
    }

    fun chargeTimeLeft(): Long = try { bm.computeChargeTimeRemaining() } catch (_: Throwable) { -1L }

    /** Заводська ємність з опису телефона, мА·год; 0 — невідомо. */
    @get:SuppressLint("PrivateApi")
    val design: Double by lazy {
        try {
            val c = Class.forName("com.android.internal.os.PowerProfile")
            (c.getMethod("getBatteryCapacity").invoke(c.getConstructor(Context::class.java).newInstance(app)) as Double).takeIf { it > 1000 } ?: 0.0
        } catch (_: Throwable) { 0.0 }
    }

    /** Скільки разів перезаряджали. З Android 14 каже система, раніше — лише через Shizuku, і не на кожному телефоні. */
    suspend fun cycles(): Int? = withContext(Dispatchers.IO) {
        val sys = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra("android.os.extra.CYCLE_COUNT", -1) ?: -1
        if (sys > 0) sys
        else if (!SystemStats.shizukuReady(app)) null
        else ShizukuManager(app).execShell("cat /sys/class/power_supply/battery/cycle_count 2>/dev/null").trim().toIntOrNull()?.takeIf { it > 0 }
    }

    fun hasUsage() = TriggerPermissions.hasUsageAccess(app)

    /** Коли яка програма була на екрані. */
    fun uses(from: Long, to: Long): List<BatteryMath.Use> {
        val ev = (app.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager).queryEvents(from - 3600_000L, to) ?: return emptyList()
        val out = ArrayList<BatteryMath.Use>(); val e = UsageEvents.Event()
        var pkg: String? = null; var since = 0L
        fun close(t: Long) { pkg?.let { if (t > since) out += BatteryMath.Use(it, since, t) }; pkg = null }
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (e.packageName != pkg) { close(e.timeStamp); pkg = e.packageName; since = e.timeStamp }
                UsageEvents.Event.ACTIVITY_PAUSED -> if (e.packageName == pkg) close(e.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> close(e.timeStamp)
            }
        }
        close(to)
        return out
    }

    class SystemUse(val pkg: String?, val uid: Int, val mah: Double, val background: Double)

    /** Підрахунок самої системи з останнього повного заряду, разом із фоном. null — Shizuku не працює або немає даних. */
    suspend fun systemStats(): List<SystemUse>? = withContext(Dispatchers.IO) {
        if (!SystemStats.shizukuReady(app)) return@withContext null
        val out = ShizukuManager(app).execShell("dumpsys batterystats 2>/dev/null | sed -n '/Estimated power use/,/^\$/p' | head -n 400")
        BatteryMath.parseStats(out).filter { it.second >= 0.5 }.take(25)
            .map { (uid, mah, bg) -> SystemUse(if (uid == 1000) "android" else app.packageManager.getPackagesForUid(uid)?.firstOrNull(), uid, mah, bg) }.ifEmpty { null }
    }
}
