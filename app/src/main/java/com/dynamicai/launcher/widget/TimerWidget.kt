package com.dynamicai.launcher.widget

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynamicai.launcher.timer.FocusTimer
import com.dynamicai.launcher.timer.TimerMode
import com.dynamicai.launcher.ui.LaunchedWhileStarted
import com.dynamicai.launcher.ui.LumenRing
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.delay

private fun clock(ms: Long, up: Boolean): String {
    val s = if (up) ms / 1000 else (ms + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

/** Віджет «Таймер»: кільце, готові тривалості, фокус і секундомір. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimerWidget(onLongPress: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val c = AppTheme.colors
    remember { FocusTimer.load(ctx); true }
    val s by FocusTimer.state.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(s.mode) }
    LaunchedEffect(s.mode, s.active) { if (s.active) tab = s.mode }
    var minutes by remember { mutableIntStateOf(10) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedWhileStarted(s) {
        now = System.currentTimeMillis()
        // Оновлення рівно на межі секунди показаного часу
        while (s.running) {
            val v = s.value(System.currentTimeMillis())
            delay((if (s.mode == TimerMode.STOPWATCH) 1000 - v % 1000 else v % 1000).coerceIn(20L, 1000L))
            now = System.currentTimeMillis()
        }
    }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun begin(mode: TimerMode, ms: Long) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        FocusTimer.start(ctx, mode, ms)
    }

    val up = tab == TimerMode.STOPWATCH
    val planned = if (tab == TimerMode.FOCUS) 25 * 60_000L else minutes * 60_000L
    val value = if (s.active) s.value(now) else if (up) 0L else planned
    val target = when {
        !s.active -> if (up) 0f else 1f
        up -> value % 60_000L / 60_000f
        else -> if (s.total > 0) value.toFloat() / s.total else 0f
    }
    val frac = animateFloatAsState(target, tween(400), label = "timerRing")
    val hot = if (tab == TimerMode.FOCUS) c.purple else c.accent

    Row(
        modifier.widgetCard().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
            LumenRing({ frac.value }, androidx.compose.ui.graphics.lerp(hot, Color.White, 0.35f), hot, c.textPrimary.copy(alpha = 0.14f), ticks = true, modifier = Modifier.fillMaxSize())
            Text(
                clock(value, up), color = if (s.active && !s.running) c.textMuted else c.textPrimary,
                fontSize = if (value >= 3_600_000L) 16.sp else 22.sp, fontWeight = FontWeight.Light, style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!s.active) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TimerMode.TIMER to "Таймер", TimerMode.FOCUS to "Фокус", TimerMode.STOPWATCH to "Секундомір").forEach { (m, l) ->
                        Pill(l, m == tab) { tab = m }
                    }
                }
                if (tab == TimerMode.TIMER) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 5, 10, 15, 30, 60).forEach { m -> Pill("$m хв", m == minutes) { minutes = m } }
                } else Text(
                    if (up) "Рахує вперед" else "25 хвилин без відволікань", color = c.textSecondary, fontSize = 12.sp
                )
                Pill("Почати", true, strong = true) { begin(tab, planned) }
            } else {
                Text(
                    when (s.mode) { TimerMode.TIMER -> "Таймер"; TimerMode.FOCUS -> "Фокус"; TimerMode.STOPWATCH -> "Секундомір" } + if (s.running) "" else " · пауза",
                    color = c.textSecondary, fontSize = 13.sp
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(if (s.running) "Пауза" else "Далі", true, strong = true) { if (s.running) FocusTimer.pause(ctx) else FocusTimer.resume(ctx) }
                    Pill("Скинути", false) { FocusTimer.reset(ctx) }
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, strong: Boolean = false, onClick: () -> Unit) {
    val c = AppTheme.colors
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (strong) c.accent.copy(alpha = 0.55f) else if (selected) c.accent.copy(alpha = 0.26f) else c.textPrimary.copy(alpha = 0.08f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp)
    ) { Text(label, color = c.textPrimary, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
}
