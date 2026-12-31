package com.dynamicai.launcher.battery

/** Розрахунки за записаними замірами. Без Android-залежностей, щоб перевіряти окремо. */
object BatteryMath {
    /** [uah] — залишок заряду, мкА·год (-1: телефон не каже); [ma] — струм: плюс — заряджається, мінус — розряджається. */
    data class Sample(val t: Long, val uah: Int, val pct: Int, val ma: Int, val mv: Int, val temp: Int, val plugged: Boolean, val screen: Boolean) {
        fun line() = "$t,$uah,$pct,$ma,$mv,$temp,${if (plugged) 1 else 0},${if (screen) 1 else 0}"
    }

    fun parse(l: String): Sample? = try {
        val p = l.split(',')
        if (p.size != 8) null else Sample(p[0].toLong(), p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6] == "1", p[7] == "1")
    } catch (_: NumberFormatException) { null }

    /** Повна ємність за лічильником заряду, мА·год; null — лічильника немає. */
    fun counterCapacity(s: List<Sample>): Double? =
        s.filter { it.uah > 0 && it.pct >= 25 }.takeLast(400).map { it.uah / 10.0 / it.pct }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

    /** Батарея з двох комірок: частина телефонів показує заряд і струм лише однієї. */
    fun cells(counterCap: Double?, design: Double): Int = if (counterCap != null && design > 0 && design / counterCap in 1.7..2.3) 2 else 1

    /** Скільки мА·год витрачено між замірами (від'ємне — додано). [cap] — повна ємність у тих самих одиницях, що й лічильник. */
    private fun used(a: Sample, b: Sample, cap: Double): Double = if (a.uah > 0 && b.uah > 0) (a.uah - b.uah) / 1000.0 else (a.pct - b.pct) / 100.0 * cap

    class Drain(val onMs: Long, val offMs: Long, val onMah: Double, val offMah: Double, val from: Long) {
        fun perHour(on: Boolean): Double? { val ms = if (on) onMs else offMs; return if (ms < 10 * 60_000L) null else (if (on) onMah else offMah) * 3_600_000.0 / ms }
    }

    /** Останній відрізок без зарядки. */
    fun sinceUnplugged(s: List<Sample>): List<Sample> { val i = s.indexOfLast { it.plugged }; return if (i == s.lastIndex) emptyList() else s.subList(i + 1, s.size) }

    fun drain(s: List<Sample>, cap: Double): Drain {
        var on = 0L; var off = 0L; var mOn = 0.0; var mOff = 0.0
        for ((a, b) in s.zipWithNext()) {
            if (a.plugged || b.plugged) continue
            val u = used(a, b, cap).coerceAtLeast(0.0)
            if (a.screen) { on += b.t - a.t; mOn += u } else { off += b.t - a.t; mOff += u }
        }
        return Drain(on, off, mOn, mOff, s.firstOrNull()?.t ?: 0L)
    }

    class Charge(val from: Long, val to: Long, val pct0: Int, val pct1: Int, val mah: Double, val maxMa: Int, val maxWatts: Double, val maxTemp: Int) {
        val avgMa: Int get() = if (to > from) (mah * 3_600_000.0 / (to - from)).toInt() else 0
    }

    /** Заряджання, найновіші першими. */
    fun charges(s: List<Sample>, cap: Double): List<Charge> {
        val out = ArrayList<Charge>(); var i = 0
        while (i < s.size) {
            if (!s[i].plugged) { i++; continue }
            var j = i; while (j + 1 < s.size && s[j + 1].plugged) j++
            val run = s.subList(i, j + 1)
            // Після 100% телефон просто стоїть на зарядці — цей час у швидкість не рахуємо
            val end = run.indexOfFirst { it.pct >= 100 }.let { if (it < 0) run.lastIndex else it }
            val a = run.first(); val b = run[end]
            if (b.pct > a.pct && b.t - a.t >= 60_000L) out += Charge(a.t, b.t, a.pct, b.pct, -used(a, b, cap), run.maxOf { it.ma }, run.maxOf { it.ma / 1000.0 * it.mv / 1000.0 }, run.maxOf { it.temp })
            i = j + 1
        }
        return out.reversed()
    }

    /** Справжня ємність: скільки влилося на кожен відсоток. Лише довгі заряджання, інакше похибка завелика. */
    fun measuredCapacity(c: List<Charge>): Double? = c.filter { it.pct1 - it.pct0 >= 25 && it.mah > 0 }.take(5).map { it.mah / (it.pct1 - it.pct0) * 100 }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

    class Use(val pkg: String, val from: Long, val to: Long)
    class AppDrain(val pkg: String, val mah: Double, val ms: Long)

    const val SCREEN_OFF = "#off"
    const val OTHER = "#other"

    /**
     * Ділить витрачений заряд між програмами за часом, який вони були на екрані.
     * Лічильник заряду оновлюється стрибками, тож ділимо від одного стрибка до наступного.
     */
    fun byApp(s: List<Sample>, uses: List<Use>, cap: Double): List<AppDrain> {
        val mah = HashMap<String, Double>(); val time = HashMap<String, Long>()
        val sorted = uses.sortedBy { it.from }; var first = 0
        val weight = HashMap<String, Double>(); var start: Sample? = null
        fun flush(end: Sample) {
            val u = start?.let { used(it, end, cap) } ?: 0.0
            val all = weight.values.sum()
            if (u > 0 && all > 0) weight.forEach { (k, w) -> mah[k] = (mah[k] ?: 0.0) + u * w / all }
            weight.clear(); start = end
        }
        for ((a, b) in s.zipWithNext()) {
            if (a.plugged || b.plugged) { weight.clear(); start = null; continue }
            if (start == null) start = a
            while (first < sorted.size && sorted[first].to <= a.t) first++
            var apps = 0L; var k = first
            while (k < sorted.size && sorted[k].from < b.t) {
                val x = sorted[k++]; val ms = minOf(x.to, b.t) - maxOf(x.from, a.t)
                if (ms <= 0) continue
                apps += ms; time[x.pkg] = (time[x.pkg] ?: 0L) + ms; weight[x.pkg] = (weight[x.pkg] ?: 0.0) + ms
            }
            val rest = (b.t - a.t - apps).coerceAtLeast(0L)
            if (rest > 0) { val key = if (a.screen) OTHER else SCREEN_OFF; time[key] = (time[key] ?: 0L) + rest; weight[key] = (weight[key] ?: 0.0) + rest * (if (a.screen) 1.0 else 0.08) }
            if (if (a.uah > 0 && b.uah > 0) b.uah != start!!.uah else b.pct != start!!.pct) flush(b)
        }
        return time.map { AppDrain(it.key, mah[it.key] ?: 0.0, it.value) }.sortedByDescending { it.mah }
    }

    /** Рядки «UID u0a123: 45.6 fg: … bg: …» з dumpsys batterystats → (uid, усього, у фоні або -1). */
    fun parseStats(out: String): List<Triple<Int, Double, Double>> {
        val re = Regex("^\\s*UID (?:u(\\d+)a(\\d+)|(\\d+)):\\s*([\\d.]+)(.*)$", RegexOption.IGNORE_CASE); val bg = Regex("\\bbg:\\s*([\\d.]+)")
        return out.lines().mapNotNull { l ->
            val g = re.find(l)?.groupValues ?: return@mapNotNull null
            val uid = if (g[3].isNotEmpty()) g[3].toInt() else g[1].toInt() * 100_000 + 10_000 + g[2].toInt()
            Triple(uid, g[4].toDoubleOrNull() ?: return@mapNotNull null, bg.find(g[5])?.groupValues?.get(1)?.toDoubleOrNull() ?: -1.0)
        }.sortedByDescending { it.second }
    }
}
