package com.dynamicai.launcher.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.drawable.toBitmap
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynamicai.launcher.battery.BatteryLog
import com.dynamicai.launcher.battery.BatteryMath
import com.dynamicai.launcher.data.AppRepository
import com.dynamicai.launcher.system.SystemStats
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val UA = Locale("uk", "UA")
internal fun batteryTime(ms: Long): String { val m = ms / 60_000; return if (m < 1) "менше хвилини" else if (m < 60) "$m хв" else if (m % 60 == 0L) "${m / 60} г" else "${m / 60} г ${m % 60} хв" }
private fun num(v: Double, digits: Int = 1) = "%.${digits}f".format(UA, v)

private class Summary(
    val scale: Int, val cap: Double, val drain: BatteryMath.Drain?, val charges: List<BatteryMath.Charge>, val measured: Double?, val lastPct: Int
)

private suspend fun summary(): Summary = withContext(Dispatchers.Default) {
    val s = BatteryLog.all()
    val counter = BatteryMath.counterCapacity(s)
    val cells = BatteryMath.cells(counter, BatteryLog.design)
    // Рахуємо в одиницях лічильника, а на екран множимо на кількість комірок
    val cap = counter ?: BatteryLog.design.takeIf { it > 0 } ?: 5000.0
    val now = BatteryMath.sinceUnplugged(s)
    val ch = BatteryMath.charges(s, cap)
    Summary(if (counter == null) 1 else cells, cap, if (now.size < 2) null else BatteryMath.drain(now, cap), ch.take(5), BatteryMath.measuredCapacity(ch), s.lastOrNull()?.pct ?: 0)
}

private class Row3(val pkg: String?, val name: String, val mah: Double, val sub: String)

private suspend fun appRows(ctx: Context, range: String, sum: Summary): List<Row3> = withContext(Dispatchers.Default) {
    val names = AppRepository.shared.value.associate { it.packageName to it.label }
    fun name(p: String) = names[p] ?: try { ctx.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } } catch (_: Throwable) { p }
    if (range == "system") return@withContext BatteryLog.systemStats().orEmpty().map { u ->
        val title = when { u.uid == 0 -> "Ядро системи"; u.uid == 1000 -> "Система Android"; u.pkg != null -> name(u.pkg); else -> "Процес ${u.uid}" }
        Row3(u.pkg, title, u.mah, if (u.background >= 0) "у фоні ${num(u.background, 0)} мА·год" else "")
    }
    val all = BatteryLog.all()
    val s = when (range) { "day" -> all.filter { it.t > System.currentTimeMillis() - 24 * 3600_000L }; "week" -> all; else -> BatteryMath.sinceUnplugged(all) }
    if (s.size < 2) return@withContext emptyList()
    BatteryMath.byApp(s, BatteryLog.uses(s.first().t, s.last().t), sum.cap).filter { it.mah * sum.scale >= 0.5 }.take(15).map {
        val mah = it.mah * sum.scale
        val title = when (it.pkg) { BatteryMath.SCREEN_OFF -> "Екран вимкнено"; BatteryMath.OTHER -> "Інше"; else -> name(it.pkg) }
        Row3(it.pkg.takeIf { p -> !p.startsWith("#") }, title, mah, batteryTime(it.ms) + if (it.ms >= 60_000L) " · ${(mah * 3_600_000.0 / it.ms).roundToInt()} мА" else "")
    }
}

/** Інструменти → Батарея: струм наживо, розхід, програми, заряджання, стан. */
@Composable
internal fun ColumnScope.BatteryPage() {
    val ctx = LocalContext.current
    val c = AppTheme.colors
    val version by BatteryLog.version.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { BatteryLog.release() } }
    var sum by remember { mutableStateOf<Summary?>(null) }
    LaunchedEffect(version) { sum = try { summary() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { sum } }

    // ── Наживо ──
    val live = remember { mutableStateListOf<BatteryMath.Sample>() }
    LaunchedWhileStarted {
        while (true) {
            withContext(Dispatchers.IO) { try { BatteryLog.read() } catch (_: Throwable) { null } }?.let { live += it; if (live.size > 90) live.removeAt(0) }
            delay(1000)
        }
    }
    val k = sum?.scale ?: 1
    val now = live.lastOrNull()
    SettingsGroup {
        if (now == null) NoteText("…") else Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            val ma = now.ma * k
            val color = if (ma > 0) c.success else if (now.plugged) c.warning else c.textPrimary
            Text(if (now.plugged) (if (ma > 0) "Заряджається" else if (now.pct >= 100) "Заряджено" else "Підключено, але заряд не росте") else "Розряджається", color = c.textSecondary, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("%,d".format(UA, abs(ma)), color = color, fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold)
                Text(" мА", color = c.textSecondary, fontSize = 17.sp, modifier = Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.weight(1f))
                Text("${num(abs(ma) / 1000.0 * now.mv / 1000.0)} Вт", color = c.textPrimary, fontSize = 20.sp, modifier = Modifier.padding(bottom = 5.dp))
            }
            CurrentLine(live.map { it.ma * k }, color)
            val seen = live.map { abs(it.ma * k) }
            Text("За ${live.size} с: від ${seen.min()} до ${seen.max()}, у середньому ${seen.average().roundToInt()} мА", color = c.textMuted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text("${now.pct}% · ${num(now.temp / 10.0)} °C · ${num(now.mv / 1000.0, 2)} В", color = c.textPrimary, fontSize = 15.sp)
            val left = if (now.plugged && ma > 0) BatteryLog.chargeTimeLeft().takeIf { it > 0 }?.let { "Повна за ${batteryTime(it)}" }
                else sum?.let { s -> s.drain?.perHour(true)?.takeIf { it > 1 }?.let { "Вистачить приблизно на ${batteryTime((s.cap * now.pct / 100 / it * 3_600_000).toLong())} з увімкненим екраном" } }
            if (left != null) Text(left, color = c.textSecondary, fontSize = 13.sp)
            if (now.temp >= 430) Text("Батарея гаряча: краще зняти чохол і не навантажувати телефон.", color = c.warning, fontSize = 13.sp)
        }
    }

    val s = sum ?: return
    // ── Розхід ──
    SettingsGroup("Розхід від останнього заряджання") {
        val d = s.drain
        if (d == null || d.onMs + d.offMs < 60_000L) NoteText("Поки немає що рахувати. Заміри з'являться за кілька хвилин роботи без зарядки.")
        else {
            Fact("Екран увімкнено", batteryTime(d.onMs), rate(d.perHour(true), s))
            Fact("Екран вимкнено", batteryTime(d.offMs), rate(d.perHour(false), s))
            Fact("Витрачено", "${num((d.onMah + d.offMah) * k, 0)} мА·год", "${num((d.onMah + d.offMah) / s.cap * 100, 0)}% батареї")
        }
    }

    // ── Програми ──
    SettingsGroup("Витрати програм") {
        val shizuku = remember { SystemStats.shizukuReady(ctx) }
        var range by remember { mutableStateOf("charge") }
        var usage by remember { mutableStateOf(BatteryLog.hasUsage()) }
        LaunchedWhileStarted { usage = BatteryLog.hasUsage() }   // повернулися з налаштувань доступу
        ChoiceRow("Період", listOf("charge" to "Від заряджання", "day" to "Доба", "week" to "Тиждень") + (if (shizuku) listOf("system" to "Разом із фоном") else emptyList()), range,
            when (range) {
                "system" -> "Підрахунок самої системи з останнього повного заряду"
                else -> "Скільки заряду пішло, поки програма була на екрані"
            }) { range = it }
        if (range != "system" && !usage) {
            LinkRow("Надати доступ до статистики", "Без нього не видно, яка програма була на екрані") {
                try { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {}
            }
        } else {
            var rows by remember(range) { mutableStateOf<List<Row3>?>(null) }
            LaunchedEffect(range, usage, if (range == "system") 0 else version, s.scale) {
                rows = try { appRows(ctx, range, s) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { emptyList() }
            }
            val list = rows
            when {
                list == null -> NoteText("Рахую…")
                list.isEmpty() -> NoteText(if (range == "system") "Система не віддала даних." else "Замірів ще замало. Зазирніть трохи згодом.")
                else -> { val total = list.sumOf { it.mah }; val top = list.first().mah; list.forEach { AppLine(it, total, top) } }
            }
        }
        if (!shizuku) NoteText("Щоб бачити й витрати у фоні, запустіть Shizuku: Android показує їх лише з його правами.")
    }

    // ── Заряджання ──
    SettingsGroup("Швидкість заряджання") {
        if (s.charges.isEmpty()) NoteText("Поставте телефон на зарядку: тут буде середня й найбільша швидкість. Так зручно порівнювати кабелі й адаптери.")
        val day = remember { SimpleDateFormat("d MMM, HH:mm", UA) }
        s.charges.forEach { x ->
            val h = (x.to - x.from) / 3_600_000.0
            Fact("${day.format(Date(x.from))} · ${x.pct0}% → ${x.pct1}%", "${"%,d".format(UA, x.avgMa * k)} мА",
                "${batteryTime(x.to - x.from)} · ${num((x.pct1 - x.pct0) / h, 0)}% за годину · до ${num(x.maxWatts * k, 0)} Вт · до ${num(x.maxTemp / 10.0, 0)} °C")
        }
    }

    // ── Сповіщення ──
    SettingsGroup("Сповіщення") {
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        fun allow() { if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        var limit by remember { mutableIntStateOf(BatteryLog.limit) }
        var heat by remember { mutableStateOf(BatteryLog.heatAlert) }
        ChoiceRow("Нагадати зняти із зарядки", listOf(0 to "Ні", 80 to "80%", 85 to "85%", 90 to "90%", 100 to "100%"), limit) { limit = it; BatteryLog.limit = it; if (it > 0) allow() }
        ToggleRow("Попередити про перегрів", heat, "Коли батарея нагріється до 45 °C") { heat = it; BatteryLog.heatAlert = it; if (it) allow() }
    }

    // ── Стан ──
    SettingsGroup("Стан батареї") {
        val cycles by produceState<Int?>(null) { value = try { BatteryLog.cycles() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null } }
        val design = BatteryLog.design
        val m = s.measured?.times(k)
        if (m != null) Fact("Ємність за заміром", "${num(m, 0)} мА·год", if (design > 0) "${num(m / design * 100, 0)}% від заводської" else null)
        if (design > 0) Fact("Заводська ємність", "${num(design, 0)} мА·год", null)
        cycles?.let { Fact("Циклів заряджання", "$it", null) }
        if (m == null) NoteText("Справжню ємність виміряємо після заряджання хоча б на 25% за раз.")
    }
}

private fun rate(perHour: Double?, s: Summary): String? = perHour?.let { "${num(it / s.cap * 100)}% за годину · ${(it * s.scale).roundToInt()} мА" }

@Composable
private fun Fact(title: String, value: String, sub: String?) {
    val c = AppTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp, lineHeight = 20.sp)
            if (sub != null) Text(sub, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AppLine(r: Row3, total: Double, top: Double) {
    val c = AppTheme.colors
    val ctx = LocalContext.current
    val ready = remember(r.pkg) { r.pkg?.let { p -> AppRepository.shared.value.firstOrNull { it.packageName == p }?.bitmap?.asImageBitmap() } }
    // Системних служб немає в меню програм — їхній значок беремо в системи
    val icon by produceState(ready, r.pkg) {
        value = ready ?: r.pkg?.let { p -> withContext(Dispatchers.IO) { try { ctx.packageManager.getApplicationIcon(p).toBitmap(96, 96).asImageBitmap() } catch (_: Throwable) { null } } }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        val pic = icon
        if (pic != null) Image(pic, null, Modifier.size(32.dp)) else Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.textPrimary.copy(alpha = 0.08f)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(r.name, color = c.textPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${num(r.mah / total * 100, 0)}%", color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp))
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.textPrimary.copy(alpha = 0.08f))) {
                Box(Modifier.fillMaxWidth((r.mah / top).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c.accent))
            }
            Text("${num(r.mah, 0)} мА·год" + if (r.sub.isEmpty()) "" else " · ${r.sub}", color = c.textSecondary, fontSize = 12.sp)
        }
    }
}

/** Струм за останні півтори хвилини; риска — нуль. */
@Composable
private fun CurrentLine(v: List<Int>, color: Color) {
    val grid = AppTheme.colors.textPrimary.copy(alpha = 0.12f)
    Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(64.dp)) {
        val hi = maxOf(0, v.maxOrNull() ?: 0).toFloat(); val lo = minOf(0, v.minOrNull() ?: 0).toFloat()
        val span = (hi - lo).coerceAtLeast(100f)
        fun y(x: Float) = size.height * (hi - x) / span
        drawLine(grid, Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
        if (v.size < 2) return@Canvas
        val step = size.width / 89f; val x0 = size.width - step * (v.size - 1)
        val p = Path().apply { v.forEachIndexed { i, a -> if (i == 0) moveTo(x0, y(a.toFloat())) else lineTo(x0 + step * i, y(a.toFloat())) } }
        drawPath(p, color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
    }
}
