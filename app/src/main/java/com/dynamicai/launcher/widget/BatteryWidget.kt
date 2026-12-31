package com.dynamicai.launcher.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dynamicai.launcher.battery.BatteryLog
import com.dynamicai.launcher.battery.BatteryMath
import com.dynamicai.launcher.ui.BatteryPage
import com.dynamicai.launcher.ui.GlassCloseButton
import com.dynamicai.launcher.ui.LaunchedWhileStarted
import com.dynamicai.launcher.ui.batteryTime
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Віджет «Батарея»: заряд, струм і потужність. Тап — усі подробиці. */
@Composable
fun BatteryWidget(onLongPress: () -> Unit, modifier: Modifier = Modifier) {
    val c = AppTheme.colors
    var s by remember { mutableStateOf<BatteryMath.Sample?>(null) }
    var scale by remember { mutableIntStateOf(1) }
    var open by remember { mutableStateOf(false) }
    LaunchedWhileStarted {
        scale = withContext(Dispatchers.IO) { try { BatteryLog.read()?.let { BatteryMath.cells(BatteryMath.counterCapacity(listOf(it)), BatteryLog.design) } } catch (_: Throwable) { null } } ?: scale
        while (true) {
            s = withContext(Dispatchers.IO) { try { BatteryLog.read() } catch (_: Throwable) { null } } ?: s
            delay(3000)
        }
    }
    Row(
        modifier.widgetCard().pointerInput(Unit) { detectTapGestures(onTap = { open = true }, onLongPress = { onLongPress() }) }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val b = s
        if (b == null) Text("…", color = c.textMuted, fontSize = 15.sp) else {
            val ma = b.ma * scale
            Text("${b.pct}%", color = if (b.plugged) c.success else if (b.pct <= 15) c.danger else c.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("${if (ma > 0) "+" else if (ma < 0) "−" else ""}${abs(ma)} мА · ${"%.1f".format(abs(ma) / 1000.0 * b.mv / 1000.0)} Вт", color = c.textPrimary, fontSize = 14.sp)
                val left = if (b.plugged) BatteryLog.chargeTimeLeft().takeIf { it > 0 } else null
                Text("${"%.1f".format(b.temp / 10.0)} °C" + if (left != null) " · повна за ${batteryTime(left)}" else "", color = c.textSecondary, fontSize = 12.sp)
            }
        }
    }
    if (open) Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.88f).clip(RoundedCornerShape(28.dp)).background(c.background).padding(horizontal = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Батарея", color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                GlassCloseButton(onClick = { open = false })
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { BatteryPage(); Spacer(Modifier.height(20.dp)) }
        }
    }
}
