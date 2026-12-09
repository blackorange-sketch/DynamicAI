package com.dynamicai.launcher

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.io.File

/**
 * Журнал пам'яті та життєвого циклу екранів: допомагає побачити витік (ріст PSS з часом)
 * і те, чи система знищує Activity, не вбиваючи процес. Показується в «Лог».
 */
object MemLog {
    private const val PREFS = "mem_log"
    private const val KEY = "lines"
    private const val MAX_LINES = 60
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    // ── Процесор ──
    private var prevCpuTicks = 0L
    private var prevCpuAt = 0L

    /** utime+stime з /proc/<stat> (поля 14 і 15, у тіках по 10 мс). */
    private fun ticksOf(statLine: String): Pair<String, Long>? {
        val l = statLine.indexOf('('); val r = statLine.lastIndexOf(')')
        if (l < 0 || r < 0) return null
        val name = statLine.substring(l + 1, r)
        val f = statLine.substring(r + 2).split(' ')
        // після «)» поле 3 має індекс 0 → utime (14) = 11, stime (15) = 12
        val u = f.getOrNull(11)?.toLongOrNull() ?: return null
        val s = f.getOrNull(12)?.toLongOrNull() ?: return null
        return name to (u + s)
    }

    /** Середнє навантаження процесу (% одного ядра) від попереднього знімка. */
    private fun cpuSincePrev(): String = try {
        val t = ticksOf(File("/proc/self/stat").readText())?.second ?: 0L
        val now = android.os.SystemClock.elapsedRealtime()
        val res = if (prevCpuAt == 0L || now - prevCpuAt < 500) "-" else
            "${(t - prevCpuTicks) * 10 * 100 / (now - prevCpuAt)}%"
        prevCpuTicks = t; prevCpuAt = now
        res
    } catch (_: Throwable) { "-" }

    /** Найважчі потоки процесу за час його життя (секунди ЦП). */
    fun threadCpu(): String = try {
        val rows = File("/proc/self/task").listFiles().orEmpty().mapNotNull { d ->
            try { ticksOf(File(d, "stat").readText()) } catch (_: Throwable) { null }
        }
        // Однойменні потоки (пули корутин тощо) складаємо разом
        val byName = rows.groupBy { it.first.replace(Regex("[-#]?\\d+$"), "") }
            .mapValues { (_, v) -> v.sumOf { it.second } }
            .entries.sortedByDescending { it.value }
        val total = byName.sumOf { it.value }.coerceAtLeast(1)
        byName.take(14).joinToString("\n") { (n, t) -> "  %-28s %7.1f с  %4.1f%%".format(n, t / 100.0, t * 100.0 / total) }
    } catch (t: Throwable) { "  (недоступно: ${t.message})" }

    fun snapshot(ctx: Context): String {
        val mi = Debug.MemoryInfo()
        Debug.getMemoryInfo(mi)
        val rt = Runtime.getRuntime()
        val javaUsed = (rt.totalMemory() - rt.freeMemory()) shr 20
        val native = Debug.getNativeHeapAllocatedSize() shr 20
        fun kb(key: String) = (mi.memoryStats[key]?.toIntOrNull() ?: 0) / 1024
        return "cpu=${cpuSincePrev()} pss=${mi.totalPss / 1024}MB java=${javaUsed}MB(heap ${kb("summary.java-heap")}) native=${native}MB(${kb("summary.native-heap")}) " +
            "gfx=${kb("summary.graphics")}MB code=${kb("summary.code")}MB stack=${kb("summary.stack")}MB " +
            "other=${kb("summary.private-other")}MB sys=${kb("summary.system")}MB apps=${com.dynamicai.launcher.data.AppRepository.shared.value.size} " +
            "threads=${Thread.getAllStackTraces().size}"
    }

    fun note(ctx: Context, event: String) {
        try {
            val up = (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 1000
            val line = "${fmt.format(Date())} pid=${Process.myPid()} up=${up}s $event ${snapshot(ctx)}"
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lines = (p.getString(KEY, "") ?: "").split('\n').filter { it.isNotBlank() }.takeLast(MAX_LINES - 1) + line
            p.edit().putString(KEY, lines.joinToString("\n")).apply()
        } catch (_: Throwable) {}
    }

    fun report(ctx: Context): String {
        val sb = StringBuilder()
        sb.appendLine("=== Пам'ять зараз ===")
        sb.appendLine(snapshot(ctx))
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val m = ActivityManager.MemoryInfo()
            am.getMemoryInfo(m)
            sb.appendLine("система: вільно=${m.availMem shr 20}MB з ${m.totalMem shr 20}MB, поріг=${m.threshold shr 20}MB, lowMemory=${m.lowMemory}")
            sb.appendLine("java max=${Runtime.getRuntime().maxMemory() shr 20}MB, memoryClass=${am.memoryClass}MB, large=${am.largeMemoryClass}MB")
        } catch (_: Throwable) {}
        try {
            File("/proc/self/status").readLines()
                .filter { it.startsWith("VmRSS") || it.startsWith("VmSwap") || it.startsWith("Threads") }
                .forEach { sb.appendLine(it.replace(Regex("\\s+"), " ")) }
        } catch (_: Throwable) {}
        sb.appendLine()
        sb.appendLine("=== Процесор: потоки за весь час роботи процесу ===")
        sb.appendLine(threadCpu())
        sb.appendLine()
        sb.appendLine("=== Журнал екранів і пам'яті (останні події) ===")
        sb.appendLine(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "(порожньо)"))
        sb.appendLine()
        return sb.toString()
    }
}
