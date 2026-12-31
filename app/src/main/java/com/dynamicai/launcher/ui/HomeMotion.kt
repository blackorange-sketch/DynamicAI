package com.dynamicai.launcher.ui

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.model.AppInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * Рух головного екрана: відкриття програми з її іконки, повернення на місце, розблокування і видалення.
 * Усі значення читаються лише під час малювання, тож анімації нічого не перекомпоновують.
 */

/** Де зараз на екрані іконки програм. */
object IconSlots {
    class Slot(val pkg: String) {
        internal var at: LayoutCoordinates? = null
        fun rect(): Rect? = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    }

    private val all = HashSet<Slot>()
    internal fun add(s: Slot) { all += s }
    internal fun remove(s: Slot) { all -= s; if (landing === s) landing = null }

    /** Остання точка дотику: одна програма може бути і в доку, і в списку. */
    var touch = Offset.Unspecified

    fun find(pkg: String, near: Offset): Slot? {
        val same = all.filter { it.pkg == pkg && it.rect() != null }
        return if (near == Offset.Unspecified) same.firstOrNull() else same.minByOrNull { (it.rect()!!.center - near).getDistanceSquared() }
    }

    /** Іконка, що саме «приземляється» після повернення. */
    internal var landing by mutableStateOf<Slot?>(null)
    internal val land = Animatable(1f)

    /** Після повернення з програми її іконка опускається на місце з легким відскоком. */
    suspend fun land(pkg: String, from: Rect, k: Float) {
        // Список міг змінитися: приземляємо лише тоді, коли іконка там, звідки відкривали
        val s = find(pkg, from.center)?.takeIf { (it.rect()!!.center - from.center).getDistance() < from.width } ?: return
        land.snapTo(0f)
        landing = s
        try { land.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 260f * k, visibilityThreshold = 0.001f)) } finally { if (landing === s) landing = null }
    }
}

/** Позначає іконку програми, щоб вікно виростало саме з неї. */
@Composable
fun Modifier.launchSlot(pkg: String?): Modifier {
    if (pkg == null) return this
    val slot = remember(pkg) { IconSlots.Slot(pkg) }
    DisposableEffect(slot) { IconSlots.add(slot); onDispose { IconSlots.remove(slot) } }
    return this.onGloballyPositioned { slot.at = it }.graphicsLayer {
        if (IconSlots.landing === slot) {
            val v = IconSlots.land.value
            val s = 1f + 0.55f * (1f - v)
            scaleX = s; scaleY = s
            alpha = (0.15f + 1.4f * v).coerceIn(0f, 1f)
        }
    }
}

/**
 * Відкриття програми. Місце, розмір і кути вікна ведуть окремі пружини, тому рух живий,
 * а перервати його можна будь-якої миті: вікно повернеться з того самого положення й з тією ж швидкістю.
 */
object LaunchMotion {
    var app by mutableStateOf<AppInfo?>(null)
        private set
    var from by mutableStateOf(Rect.Zero)
        private set
    val place = Animatable(0f)
    val size = Animatable(0f)
    val corner = Animatable(0f)

    /** Наскільки головний екран відступив углиб: 0..1. */
    val depth: Float get() = size.value.coerceIn(0f, 1f)

    /** Жорсткість пружин росте як квадрат швидкості: тоді тривалість міняється рівно в стільки ж разів. */
    fun pace(speedPercent: Int): Float = (speedPercent / 100f).let { it * it }.coerceAtLeast(0.05f)

    suspend fun open(a: AppInfo, rect: Rect, k: Float) {
        // Інша програма посеред руху — починаємо з її іконки
        if (app?.packageName != a.packageName) { place.snapTo(0f); size.snapTo(0f); corner.snapTo(0f) }
        app = a; from = rect
        coroutineScope {
            launch { place.animateTo(1f, spring(0.86f, 420f * k, 0.001f)) }
            launch { size.animateTo(1f, spring(0.92f, 270f * k, 0.001f)) }
            launch { corner.animateTo(1f, spring(1f, 190f * k, 0.001f)) }
        }
    }

    suspend fun back(k: Float) {
        coroutineScope {
            launch { place.animateTo(0f, spring(0.8f, 460f * k, 0.001f)) }
            launch { size.animateTo(0f, spring(0.74f, 360f * k, 0.001f)) }
            launch { corner.animateTo(0f, spring(1f, 420f * k, 0.001f)) }
        }
        app = null
    }

    suspend fun hide() { place.snapTo(0f); size.snapTo(0f); corner.snapTo(0f); app = null }
}

/** Розблокування: віджети, пошук, папки й док по черзі злітаються на місця. */
object UnlockMotion {
    private const val TOTAL = 1000f
    private const val STEP = 55f
    private const val ONE = 460f
    internal val clock = Animatable(1f)
    private var armed = false
    private var presentAt = 0L
    private var job: Job? = null

    /** Рух одного елемента: спершу швидко, наприкінці трохи далі свого місця і назад. */
    internal fun progress(order: Int): Float {
        val c = clock.value
        if (c >= 1f) return 1f
        val x = ((c * TOTAL - order.coerceAtMost(9) * STEP) / ONE).coerceIn(0f, 1f) - 1f
        return 1f + 2.4f * x * x * x + 1.4f * x * x
    }

    internal suspend fun screenOff() { armed = true; presentAt = 0L; job?.cancel(); clock.snapTo(0f) }
    internal fun present() { if (armed) presentAt = SystemClock.elapsedRealtime() }

    /** Нічого не має лишитися прихованим після перестворення екрана. */
    internal suspend fun recover(ctx: Context, scope: CoroutineScope, speedPercent: Int) { if (armed) play(ctx, scope, speedPercent) else clock.snapTo(1f) }

    /** true — зараз грає (або чекає розблокування) ця анімація, а не звичайне повернення. */
    fun play(ctx: Context, scope: CoroutineScope, speedPercent: Int): Boolean {
        if (!armed) return job?.isActive == true
        // Розблокували давно й були в іншій програмі: це вже не розблокування
        if (speedPercent <= 0 || (presentAt != 0L && SystemClock.elapsedRealtime() - presentAt > 1500)) {
            armed = false
            scope.launch { clock.snapTo(1f) }
            return false
        }
        job?.cancel()
        job = scope.launch {
            val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            var n = 0
            // Далі нагадає ACTION_USER_PRESENT
            while (km.isKeyguardLocked) { if (n++ > 100) return@launch; delay(40) }
            armed = false
            clock.snapTo(0f)
            clock.animateTo(1f, tween((TOTAL * 100 / speedPercent).toInt(), easing = LinearEasing))
        }
        return true
    }
}

/** [rise] — звідки прилітає, у dp: додатне — знизу, від'ємне — згори. */
fun Modifier.flyIn(order: Int, rise: Float = 70f): Modifier = graphicsLayer {
    val p = UnlockMotion.progress(order)
    if (p != 1f) {
        translationY = (1f - p) * rise.dp.toPx()
        val s = 0.8f + 0.2f * p
        scaleX = s; scaleY = s
        alpha = (p * 1.5f).coerceIn(0f, 1f)
    }
}

/** Стежить за екраном і блокуванням, поки головний екран існує. */
@Composable
fun UnlockWatcher(ctx: Context, scope: CoroutineScope, speed: () -> Int, onScreen: () -> Boolean) {
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_OFF) { if (speed() > 0) scope.launch { UnlockMotion.screenOff() }; return }
                // Без блокування (або після дзвінка з датчиком наближення) USER_PRESENT не приходить
                if (i.action == Intent.ACTION_USER_PRESENT || !(c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) UnlockMotion.present()
                if (onScreen()) UnlockMotion.play(ctx, scope, speed())
            }
        }
        val app = ctx.applicationContext
        app.registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) })
        onDispose { try { app.unregisterReceiver(r) } catch (_: Throwable) {} }
    }
}

/** Видалена програма розсипається на частинки кольорів своєї іконки. */
object IconBurst {
    internal class Bit(val x: Float, val y: Float, val vx: Float, val vy: Float, val size: Float, val color: Color)
    internal class Burst(val bits: List<Bit>)
    internal val live = mutableStateListOf<Burst>()

    private var waiting: String? = null
    private var rect: Rect? = null
    private var since = 0L

    /** Людина попросила видалити програму: запам'ятовуємо, де її іконка, поки вона ще на екрані. */
    fun expect(pkg: String) {
        waiting = pkg; since = SystemClock.elapsedRealtime()
        rect = IconSlots.find(pkg, IconSlots.touch)?.rect()
    }

    fun removed(pkg: String, icon: Bitmap?) {
        if (pkg != waiting) return
        waiting = null
        val r = rect ?: return
        if (icon == null || SystemClock.elapsedRealtime() - since > 120_000) return
        val n = 13
        val small = Bitmap.createScaledBitmap(icon, n, n, true)
        val cell = r.width / n
        val bits = ArrayList<Bit>(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            val c = small.getPixel(x, y)
            if (c ushr 24 < 60) continue
            val dx = x - (n - 1) / 2f; val dy = y - (n - 1) / 2f
            val angle = kotlin.math.atan2(dy, dx) + Random.nextFloat() * 0.9f - 0.45f
            val speed = r.width * (1.1f + Random.nextFloat() * 2.4f)
            bits += Bit(r.left + (x + 0.5f) * cell, r.top + (y + 0.5f) * cell, cos(angle) * speed, sin(angle) * speed - r.width * 1.3f, cell * (0.7f + Random.nextFloat() * 0.7f), Color(c))
        }
        live += Burst(bits)
    }
}

@Composable
fun IconBurstLayer() {
    val gravity = with(LocalDensity.current) { 900.dp.toPx() }
    if (LocalAnimSpeed.current <= 0) { LaunchedEffect(IconBurst.live.size) { IconBurst.live.clear() }; return }
    IconBurst.live.forEach { b ->
        key(b) {
            val p = remember { Animatable(0f) }
            LaunchedEffect(Unit) { p.animateTo(1f, tween(850, easing = LinearEasing)); IconBurst.live.remove(b) }
            Canvas(Modifier.fillMaxSize()) {
                val t = p.value * 0.85f
                val left = 1f - p.value
                // Опір повітря: розліт швидкий на початку і майже зупиняється
                val fly = (1f - kotlin.math.exp(-3.2f * t)) / 3.2f
                for (q in b.bits) {
                    val s = q.size * (0.35f + 0.65f * left)
                    drawRoundRect(
                        q.color.copy(alpha = q.color.alpha * (left * 1.7f).coerceAtMost(1f)),
                        Offset(q.x + q.vx * fly - s / 2f, q.y + q.vy * fly + gravity * t * t / 2f - s / 2f), Size(s, s), CornerRadius(s * 0.35f)
                    )
                }
            }
        }
    }
}
