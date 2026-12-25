package com.dynamicai.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import com.dynamicai.launcher.model.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import android.app.ActivityOptions
import android.graphics.drawable.ColorDrawable

class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val cache = AppsCache(context)

    // Обмежує і паралелізм, і кількість тредів у пулі
    private val ioLimited = Dispatchers.IO.limitedParallelism(4)

    private val placeholderIcon: Drawable = ColorDrawable(0xFF1E1E1E.toInt())

    companion object {
        /**
         * Один список додатків на весь процес. Лаунчер, док, пошук, голос і агент раніше кожен
         * вантажили власну копію з іконками (по ~15–30 МБ бітмапів на копію).
         */
        val shared = kotlinx.coroutines.flow.MutableStateFlow<List<AppInfo>>(emptyList())

        /** Готовий спільний список або (якщо лаунчер ще не завантажив) свіже завантаження. */
        suspend fun sharedOrLoad(ctx: Context): List<AppInfo> =
            shared.value.takeIf { it.isNotEmpty() } ?: AppRepository(ctx.applicationContext).loadInstalledApps().also {
                if (shared.value.isEmpty()) shared.value = it
            }
    }


    private fun mapCategory(cat: Int): String = when (cat) {
        ApplicationInfo.CATEGORY_GAME -> "games"
        ApplicationInfo.CATEGORY_SOCIAL -> "social"
        ApplicationInfo.CATEGORY_AUDIO,
        ApplicationInfo.CATEGORY_VIDEO,
        ApplicationInfo.CATEGORY_IMAGE -> "media"
        ApplicationInfo.CATEGORY_PRODUCTIVITY,
        ApplicationInfo.CATEGORY_NEWS -> "tools"
        ApplicationInfo.CATEGORY_MAPS -> "maps"
        else -> "other"
    }

    // ── Дисковий кеш іконок 128 px ──
    // Холодний старт раніше вантажив усі ~300 іконок через PackageManager (повільно, і прошивка nubia ще й
    // шукає їх у своєму кеші з помилками). Тепер — готові PNG; ім'я містить час оновлення пакета,
    // тож оновлений додаток автоматично отримує свіжу іконку.
    private val iconDir by lazy { java.io.File(context.filesDir, "icon_cache").apply { mkdirs() } }

    private fun updateTimes(): Map<String, Long> = try {
        pm.getInstalledPackages(0).associate { it.packageName to it.lastUpdateTime }
    } catch (_: Throwable) { emptyMap() }

    private fun iconName(pkg: String, lut: Long) = "$pkg@$lut.png"

    // ── Зміна теми телефона ──
    // Тема міняє іконки, не оновлюючи самих додатків, і єдиної системної події про це немає (у nubia — свій механізм).
    // Тому перемальовуємо кілька іконок-зразків і порівнюємо з минулим відбитком.
    private val probePrefs = context.getSharedPreferences("icon_probe", Context.MODE_PRIVATE)

    /** Відбитки зразків: "пакет@час оновлення" → хеш пікселів. */
    suspend fun iconProbe(apps: List<AppInfo>): Map<String, Int> = withContext(Dispatchers.IO) {
        // Календар і годинник малюють поточну дату/час, тож змінюються й без теми
        val usable = apps.filter { a -> listOf("calendar", "clock").none { it in a.packageName.lowercase() } }.sortedBy { it.packageName }
        fun List<AppInfo>.spread(n: Int) = if (size <= n) this else List(n) { this[it * size / n] }
        val sample = usable.filter { it.isSystem }.spread(8) + usable.filter { !it.isSystem }.spread(4)
        val px = IntArray(32 * 32)
        val out = HashMap<String, Int>()
        for (a in sample) try {
            val t = pm.getPackageInfo(a.packageName, 0).lastUpdateTime
            val b = pm.getApplicationIcon(a.packageName).toBitmap(32, 32, Bitmap.Config.ARGB_8888)
            b.getPixels(px, 0, 32, 0, 0, 32, 32)
            out["${a.packageName}@$t"] = px.contentHashCode()
        } catch (_: Throwable) {}
        out
    }

    /** true — іконки змінилися (або відбитка ще немає, тож кеш міг застаріти раніше). */
    fun iconsChanged(probe: Map<String, Int>): Boolean {
        if (probe.isEmpty()) return false
        val old = probePrefs.all
        return old.isEmpty() || probe.any { (k, v) -> old[k] != null && old[k] != v }
    }

    fun saveProbe(probe: Map<String, Int>) {
        if (probe.isEmpty()) return
        probePrefs.edit().clear().apply { probe.forEach { (k, v) -> putInt(k, v) } }.apply()
    }

    /** Зберігає іконки, яких ще немає на диску, і прибирає застарілі. [overwrite] — переписати всі (зміна теми). */
    suspend fun saveIcons(apps: List<AppInfo>, overwrite: Boolean = false) = withContext(Dispatchers.IO) {
        try {
            if (overwrite) iconDir.listFiles()?.forEach { it.delete() }
            val lut = updateTimes()
            val existing = iconDir.list()?.toHashSet() ?: hashSetOf()
            val keep = HashSet<String>()
            for (a in apps) {
                val t = lut[a.packageName] ?: continue
                val name = iconName(a.packageName, t)
                keep += name
                if (name in existing) continue
                val b = a.bitmap ?: continue
                try { java.io.FileOutputStream(java.io.File(iconDir, name)).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: Throwable) {}
            }
            existing.filter { it !in keep }.forEach { java.io.File(iconDir, it).delete() }
        } catch (_: Throwable) {}
    }

    suspend fun loadCached(): List<AppInfo> = withContext(Dispatchers.IO) {
        val list = cache.load()
        val lut = updateTimes()   // один виклик замість 300
        coroutineScope {
            list.map { cached ->
                async(ioLimited) {
                    val t = lut[cached.packageName]
                    val fromDisk = t?.let { tt ->
                        val f = java.io.File(iconDir, iconName(cached.packageName, tt))
                        if (f.exists()) try { android.graphics.BitmapFactory.decodeFile(f.path) } catch (_: Throwable) { null } else null
                    }
                    // Повнорозмірний Drawable одразу перетворюємо на 128 px і не тримаємо
                    val bmp = fromDisk ?: try { loadIconOnly(cached.packageName).toBitmap(128, 128) } catch (_: Throwable) { null }
                    val cat = cached.category.ifEmpty {
                        mapCategory(try { pm.getApplicationInfo(cached.packageName, 0).category } catch (_: Throwable) { ApplicationInfo.CATEGORY_UNDEFINED })
                    }
                    AppInfo(
                        label = cached.label,
                        packageName = cached.packageName,
                        icon = placeholderIcon,
                        isSystem = cached.isSystem,
                        bitmap = bmp,
                        category = cat
                    )
                }
            }.awaitAll()
        }
    }

    /** Дешевий підпис списку встановлених додатків (без завантаження іконок) — щоб не перезавантажувати все зайвий раз. */
    suspend fun packageSignature(): Int = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.packageName }.distinct().sorted().joinToString(",").hashCode()   // порядок від системи не гарантований
    }

    /**
     * [reuse] — уже завантажені додатки: їхні іконки беремо готовими (крім пакетів із [force]).
     * Повне перевантаження всіх ~300 іконок створювало десятки МБ нових бітмапів за раз.
     */
    suspend fun loadInstalledApps(reuse: Map<String, AppInfo> = emptyMap(), force: Set<String> = emptySet()): List<AppInfo> = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)

        val seen = HashSet<String>()
        data class Raw(val label: String, val pkg: String, val isSystem: Boolean, val category: String)
        val unique = ArrayList<Raw>(resolveInfos.size)
        for (ri in resolveInfos) {
            val appInfo = ri.activityInfo?.applicationInfo ?: continue
            val pkg = appInfo.packageName
            if (!seen.add(pkg)) continue
            val label = ri.loadLabel(pm).toString()
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            unique.add(Raw(label, pkg, isSystem, mapCategory(appInfo.category)))
        }

        val result = coroutineScope {
            unique.map { r ->
                async(ioLimited) {
                    val old = reuse[r.pkg]?.takeIf { r.pkg !in force && it.bitmap != null }
                    val bmp = old?.bitmap ?: run {
                        val icon = try { pm.getApplicationIcon(r.pkg) } catch (_: Throwable) { pm.defaultActivityIcon }
                        try { icon.toBitmap(128, 128) } catch (_: Throwable) { null }
                    }
                    AppInfo(r.label, r.pkg, placeholderIcon, r.isSystem, bmp, r.category)
                }
            }.awaitAll()
        }

        result.sortedBy { it.label.lowercase() }
    }

    /** Один додаток (для миттєвої вставки після встановлення). null — якщо в нього немає іконки в меню. */
    suspend fun loadApp(pkg: String): AppInfo? = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(pkg)
        }
        val ri = try { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL).firstOrNull() } catch (_: Throwable) { null }
            ?: return@withContext null
        val appInfo = ri.activityInfo?.applicationInfo ?: return@withContext null
        val icon = try { pm.getApplicationIcon(pkg) } catch (_: Throwable) { pm.defaultActivityIcon }
        val bmp = try { icon.toBitmap(128, 128) } catch (_: Throwable) { null }
        AppInfo(
            ri.loadLabel(pm).toString(), pkg, placeholderIcon,
            (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0, bmp, mapCategory(appInfo.category)
        )
    }

    @Suppress("UNUSED_PARAMETER") fun forgetIcon(pkg: String) {}

    private fun loadIconOnly(packageName: String): Drawable = try {
        pm.getApplicationIcon(packageName)
    } catch (_: Throwable) {
        pm.defaultActivityIcon
    }

    fun launchApp(packageName: String, smooth: Boolean = false): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            // smooth: власна анімація лаунчера вже грає, тож системну замінюємо м'яким перетином
            val opts = if (smooth) ActivityOptions
                .makeCustomAnimation(context, com.dynamicai.launcher.R.anim.launch_fade_in, 0).toBundle() else null
            context.startActivity(intent, opts)
            true
        } catch (_: Exception) {
            false
        }
    }
}
