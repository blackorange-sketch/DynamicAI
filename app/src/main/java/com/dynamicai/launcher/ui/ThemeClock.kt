package com.dynamicai.launcher.ui

import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.dynamicai.launcher.data.WeatherState
import com.dynamicai.launcher.ui.theme.PhoneTheme
import io.github.blackorange.themekit.ThemeClockView

/** Чи показувати годинник із теми телефона замість нашого. */
val LocalThemeClock = compositionLocalOf { true }

/** Живий годинник теми з погодою. [onFail] — скрипт не читається, треба показати звичайний. */
@Composable
fun ThemeClock(
    look: PhoneTheme.Look,
    weather: WeatherState,
    showWeather: Boolean,
    onLongPress: (() -> Unit)?,
    onFail: () -> Unit,
    modifier: Modifier = Modifier,
    onWeatherTap: (() -> Unit)? = null
) {
    val longPress by rememberUpdatedState(onLongPress)
    val weatherTap by rememberUpdatedState(onWeatherTap)
    LaunchedEffect(look) { PhoneTheme.clockShown() }
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { c ->
            ThemeClockView(c).apply {
                setOnClickListener {
                    // Що під пальцем: дата, погода чи годинник
                    val to = when (touched()) {
                        ThemeClockView.WEATHER -> { weatherTap?.invoke(); null }
                        ThemeClockView.DATE -> Intent(
                            Intent.ACTION_VIEW,
                            CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(System.currentTimeMillis().toString()).build()
                        )
                        else -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
                    }
                    try {
                        to?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    } catch (_: Exception) {}
                }
                setOnLongClickListener { longPress?.invoke(); true }
            }
        },
        update = { v ->
            if (v.tag != look.theme.version) { v.reset(); v.tag = look.theme.version }
            val ok = try { v.script(look.clock) } catch (_: Throwable) { false }
            if (!ok) onFail() else try {
                v.weather(if (showWeather) days(weather) else emptyList())
            } catch (_: Throwable) {}
        }
    )
}

private fun days(weather: WeatherState): List<Map<String, Any>> {
    val w = weather as? WeatherState.Data ?: return emptyList()
    // Перший день прогнозу — сьогодні, його замінює поточна погода. Міста в даних погоди немає
    return listOf(ThemeClockView.day("", w.tempC, w.tempMin, w.tempMax, w.description, miType(w.icon))) +
        w.forecast.drop(1).map { ThemeClockView.day("", it.tempMax, it.tempMin, it.tempMax, it.description, miType(it.icon)) }
}

/** Значки WeatherRepository.weatherIcon → номери погоди Xiaomi. */
private fun miType(icon: String): Int = when (icon) {
    "☀️" -> 0
    "⛅" -> 1
    "☁️" -> 2
    "🌫️" -> 3
    "⛈️" -> 7
    "🌧️" -> 10
    "🌦️" -> 11
    "❄️" -> 17
    else -> 1
}
