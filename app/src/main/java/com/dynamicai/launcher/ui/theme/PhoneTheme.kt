package com.dynamicai.launcher.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.dynamicai.launcher.data.LauncherSettings
import io.github.blackorange.themekit.ThemeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Тема, застосована в нашому додатку Nubia Themes. Він сам віддає її лаунчеру (див. themekit/ThemeClient);
 * копія лежить у нас, тож вигляд є одразу після старту і без запущеного Nubia Themes.
 */
object PhoneTheme {
    /** Усе, що беремо з теми, вже підготовлене до малювання. */
    class Look(
        val theme: ThemeClient.Theme,
        val font: FontFamily?,
        val iconShape: Shape?,
        val dock: Drawable?,
        val dotOn: Drawable?,
        val dotOff: Drawable?,
        val clock: File?,
        val hasWallpaper: Boolean
    )

    /** Отримана тема, навіть якщо користувач вимкнув її вигляд. */
    var look by mutableStateOf<Look?>(null)
        private set
    private var enabled by mutableStateOf(true)

    /** Тема, якою зараз малюємо; null — звичайний вигляд лаунчера. */
    val active: Look? get() = if (enabled) look else null

    /** Змінюється з кожною застосованою темою (0 — теми немає). */
    val version = MutableStateFlow(0L)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var client: ThemeClient? = null
    private lateinit var app: Context
    private var job: Job? = null
    private var again = false
    private var askedAt = 0L

    fun start(ctx: Context) {
        if (client != null) return
        app = ctx.applicationContext
        enabled = app.getSharedPreferences("dynamicai_settings", Context.MODE_PRIVATE).getBoolean("phoneTheme", true)
        val c = ThemeClient(app).also { client = it }
        try { show(c.saved()?.let(::prepare)) } catch (_: Throwable) {}
        refresh(force = true)
    }

    fun onSettings(s: LauncherSettings) { enabled = s.phoneTheme }

    /** Питає поточну тему. Без [force] — не частіше ніж раз на 5 хв (на випадок, якщо сповіщення пропущено). */
    fun refresh(force: Boolean = false) {
        val c = client ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - askedAt < 5 * 60_000L) return
        if (job?.isActive == true) { again = true; return }
        askedAt = now
        job = scope.launch {
            // Повторна підписка дешева, а Nubia Themes могли встановити вже після старту лаунчера
            try { c.watch { refresh(force = true) } } catch (_: Throwable) {}
            do {
                again = false
                try {
                    val next = withContext(Dispatchers.IO) {
                        val t = c.load()
                        if (t != null && t.version == look?.theme?.version) look else t?.let(::prepare)
                    }
                    if (next !== look) show(next)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) {}
            } while (again)
        }
    }

    private fun show(l: Look?) {
        look = l
        version.value = l?.theme?.version ?: 0L
    }

    private fun prepare(t: ThemeClient.Theme): Look {
        fun pic(n: String): Drawable? = try { t.drawable(app, n) } catch (_: Throwable) { null }
        return Look(
            theme = t,
            font = try { fontOf(t) } catch (_: Throwable) { null },
            iconShape = PathShape.parse(t.iconShape),
            dock = pic("dock"),
            dotOn = pic("dot_on"),
            dotOff = pic("dot_off"),
            clock = t.clockScript()?.takeIf { tries(t.version) < 2 },
            hasWallpaper = t.home() != null
        )
    }

    // ── Запобіжник годинника ──
    // Годинник теми — чужий скрипт. Якщо лаунчер двічі поспіль падає в перші секунди після його показу,
    // для цієї теми лишаємо звичайний годинник, щоб головний екран не впав у нескінченний перезапуск.
    private val guard get() = app.getSharedPreferences("phone_theme", Context.MODE_PRIVATE)
    private fun tries(v: Long): Int = if (guard.getLong("clock_version", 0L) == v) guard.getInt("clock_tries", 0) else 0
    private var guarded = 0L

    fun clockShown() {
        val v = look?.theme?.version ?: return
        if (guarded == v) return
        guarded = v
        guard.edit().putLong("clock_version", v).putInt("clock_tries", tries(v) + 1).commit()
        scope.launch {
            delay(5_000)
            guard.edit().putInt("clock_tries", 0).apply()
        }
    }
}

/** Фото фону, яке справді треба показати: шпалери теми (системні) мають перевагу, якщо їх не вимкнено. */
val LauncherSettings.shownBackground: String
    get() = if (phoneThemeWallpaper && PhoneTheme.active?.hasWallpaper == true) "" else backgroundImageUri

/** Кольори теми телефона поверх нашої. Колір, з яким не видно було б тексту, пропускаємо. */
internal fun AppColors.withPhoneTheme(t: ThemeClient.Theme): AppColors {
    var c = this
    if (t.accent != 0) {
        var a = Color(t.accent).copy(alpha = 1f)
        // Чорний акцент на темному тлі (чи білий на світлому) не видно — підтягуємо до кольору тексту
        if (contrast(a, background) < 2f) a = lerp(a, textPrimary.copy(alpha = 1f), 0.55f)
        c = c.copy(accent = a, accentLight = lerp(a, Color.White, 0.4f), accentDark = lerp(a, Color.Black, 0.3f))
    }
    val card = Color(if (isDark) t.cardNight else t.cardDay)
    if (card.alpha > 0f) {
        val solid = card.copy(alpha = card.alpha.coerceAtLeast(0.6f))
        if (contrast(solid.compositeOver(background), textPrimary) >= 4.5f) {
            c = c.copy(glassBackground = solid, glassBackgroundAlt = solid.copy(alpha = solid.alpha * 0.88f))
            val edge = Color(if (isDark) t.cardNightEdge else t.cardDayEdge)
            if (edge.alpha > 0f) c = c.copy(glassBorder = edge)
        }
    }
    return c
}

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return if (x > y) x / y else y / x
}

// FontFamily(typeface) ігнорує fontWeight, і весь текст стає однієї товщини, тому кожна вага — окремий шрифт
private class ThemeFace(override val weight: FontWeight, val face: Typeface) :
    AndroidFont(FontLoadingStrategy.Blocking, ThemeFaceLoader, FontVariation.Settings()) {
    override val style: FontStyle = FontStyle.Normal
}

private object ThemeFaceLoader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? = (font as? ThemeFace)?.face
    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? = loadBlocking(context, font)
}

private fun fontOf(t: ThemeClient.Theme): FontFamily? {
    val l = listOf(300, 400, 500, 600, 700).mapNotNull { w -> t.font(w)?.let { ThemeFace(FontWeight(w), it) } }
    return if (l.isEmpty()) null else FontFamily(l)
}

/** Форма значків теми: SVG path на полі 100×100. */
private class PathShape(private val path: Path) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = Path().apply {
            addPath(path)
            transform(Matrix().apply { scale(size.width / 100f, size.height / 100f) })
        }
        return Outline.Generic(p)
    }

    companion object {
        fun parse(s: String?): Shape? = try {
            if (s.isNullOrBlank()) null else {
                val p = PathParser().parsePathString(s).toPath()
                val b = p.getBounds()
                if (b.width in 70f..101f && b.height in 70f..101f) PathShape(p) else null
            }
        } catch (_: Throwable) { null }
    }
}
