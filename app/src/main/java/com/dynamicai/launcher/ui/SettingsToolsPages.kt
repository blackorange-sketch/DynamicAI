package com.dynamicai.launcher.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynamicai.launcher.AppListViewModel
import com.dynamicai.launcher.CrashDiagnostics
import com.dynamicai.launcher.data.AppRepository
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.macro.BtDevicePickerDialog
import com.dynamicai.launcher.model.AppInfo
import com.dynamicai.launcher.smarthome.VacuumControl
import com.dynamicai.launcher.suggestion.BrowserBridge
import com.dynamicai.launcher.system.BluetoothManager
import com.dynamicai.launcher.system.ShizukuManager
import com.dynamicai.launcher.ui.theme.AppTheme
import com.dynamicai.launcher.util.BackupManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Налаштування → Інструменти. */
@Composable
internal fun ColumnScope.ToolsPage(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit, actions: SettingsActions) {
    val ctx = LocalContext.current
    SettingsGroup {
        LinkRow("Макроси", "Ланцюжки дій за командою, часом або подією") { actions.openMacros() }
        LinkRow("Нотатки") { actions.openNotes() }
        LinkRow("Батарея", "Швидкість зарядки, розхід, витрати програм") { actions.openPage("tools:battery") }
    }
    SettingsGroup("Застосунки й пошук") {
        LinkRow("Застосунки за замовчуванням", "Браузер, музика, карти…") { actions.openPage("tools:defaults") }
        ToggleRow("Підказки з інтернету", settings.webSuggest, "Текст пошуку надсилається до Google") { onChange(settings.copy(webSuggest = it)) }
        val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (!ok) Toast.makeText(ctx, "Без дозволу закладки браузера не показуються", Toast.LENGTH_LONG).show()
        }
        ToggleRow("Закладки й історія OperaFast", settings.browserSuggest) { on ->
            if (on) {
                if (!BrowserBridge.installed(ctx)) Toast.makeText(ctx, "OperaFast не встановлено", Toast.LENGTH_LONG).show()
                else if (!BrowserBridge.hasAccess(ctx)) perm.launch(BrowserBridge.PERM)
            }
            onChange(settings.copy(browserSuggest = on))
        }
    }
    SettingsGroup("Пристрої") {
        LinkRow("Авто", settings.carBtName.ifBlank { "Не налаштовано" }) { actions.openPage("tools:car") }
        LinkRow("Робот-пилосос", settings.vacuumIp.ifBlank { "Не налаштовано" }) { actions.openPage("tools:vacuum") }
    }
    SettingsGroup {
        LinkRow("Модулі", "Wild Rift, розпізнавання й переклад екрана") {
            ctx.startActivity(Intent(ctx, ModuleManagerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Інструменти → Застосунки за замовчуванням. */
@Composable
internal fun ColumnScope.DefaultAppsPage(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    val ctx = LocalContext.current
    val apps by produceState<List<AppInfo>>(emptyList()) { value = AppRepository.sharedOrLoad(ctx) }
    SettingsGroup {
        NoteText("Що відкривати на команди «подзвони», «проклади маршрут», «увімкни музику». «Системний» — той, що вибрано в Android.")
        AppPick("Браузер", settings.defaultBrowser, apps) { onChange(settings.copy(defaultBrowser = it)) }
        AppPick("Музика", settings.defaultMusicApp, apps) { onChange(settings.copy(defaultMusicApp = it)) }
        AppPick("Карти", settings.defaultMaps, apps) { onChange(settings.copy(defaultMaps = it)) }
        AppPick("Телефон", settings.defaultDialer, apps) { onChange(settings.copy(defaultDialer = it)) }
        AppPick("SMS", settings.defaultSms, apps) { onChange(settings.copy(defaultSms = it)) }
        AppPick("Пошта", settings.defaultEmail, apps) { onChange(settings.copy(defaultEmail = it)) }
        AppPick("Камера", settings.defaultCamera, apps) { onChange(settings.copy(defaultCamera = it)) }
    }
}

@Composable
private fun AppPick(title: String, current: String, apps: List<AppInfo>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val c = AppTheme.colors
    LinkRow(title, if (current.isBlank()) "Системний" else apps.find { it.packageName == current }?.label ?: current) { open = true }
    if (!open) return
    var query by remember { mutableStateOf("") }
    val shown = remember(query, apps) { if (query.isBlank()) apps else apps.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    AnimatedAlertDialog(
        onDismissRequest = { open = false },
        containerColor = c.surface,
        title = { Text(title, color = c.textPrimary, fontSize = 18.sp) },
        text = {
            Column {
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 15.sp), cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(c.textPrimary.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 11.dp),
                    decorationBox = { inner -> if (query.isEmpty()) Text("Знайти застосунок", color = c.textMuted, fontSize = 15.sp); inner() }
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    if (query.isBlank()) item { AppPickLine("Системний", null, current.isBlank()) { onPick(""); open = false } }
                    items(shown, key = { it.packageName }) { app ->
                        AppPickLine(app.label, app, app.packageName == current) { onPick(app.packageName); open = false }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Закрити", color = c.accent) } }
    )
}

@Composable
private fun AppPickLine(label: String, app: AppInfo?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp)) { app?.bitmap?.let { b -> Image(remember(b) { b.asImageBitmap() }, contentDescription = null, modifier = Modifier.fillMaxSize()) } }
        Spacer(Modifier.width(12.dp))
        Text(label, color = AppTheme.colors.textPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Default.Check, contentDescription = "Вибрано", tint = AppTheme.colors.accent, modifier = Modifier.size(20.dp))
    }
}

/** Приховані застосунки: повернути один або всі. */
@Composable
internal fun HiddenAppsDialog(vm: AppListViewModel, onDismiss: () -> Unit) {
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val list = remember(hidden, apps) { apps.filter { it.packageName in hidden }.sortedBy { it.label.lowercase() } }
    val c = AppTheme.colors
    AnimatedAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Приховані застосунки", color = c.textPrimary, fontSize = 18.sp) },
        text = {
            if (list.isEmpty()) Text("Прихованих немає. Щоб сховати застосунок, утримуйте його іконку.", color = c.textSecondary, fontSize = 14.sp)
            else LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(list, key = { it.packageName }) { app ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        app.bitmap?.let { b -> Image(remember(b) { b.asImageBitmap() }, contentDescription = null, modifier = Modifier.size(32.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Text(app.label, color = c.textPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.unhideApp(app.packageName) }) { Text("Показати", color = c.accent) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрити", color = c.accent) } },
        dismissButton = { if (list.isNotEmpty()) TextButton(onClick = { vm.clearHidden() }) { Text("Показати всі", color = c.textSecondary) } }
    )
}

/** Інструменти → Авто. */
@Composable
internal fun ColumnScope.CarPage(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SettingsGroup {
        LinkRow("Bluetooth-пристрій авто", settings.carBtName.ifBlank { "Не вибрано" }) { open = true }
        NoteText("Команда «увімкни музику в машині» вмикає інтернет і Bluetooth, підключається до авто й запускає YouTube Music. Режим польоту й мобільні дані перемикаються через Shizuku.")
    }
    if (open) BtDevicePickerDialog(
        title = "Bluetooth-пристрій авто", current = settings.carBtName, anyLabel = "Не вибрано",
        onPick = { onChange(settings.copy(carBtName = it)); open = false }, onDismiss = { open = false }
    )
}

/** Інструменти → Робот-пилосос. */
@Composable
internal fun ColumnScope.VacuumPage(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    SettingsGroup {
        NoteText("Команди: «запусти пилосос», «пилосос додому», «де пилосос». Телефон має бути в тій самій мережі Wi-Fi.")
        FieldRow("IP-адреса", settings.vacuumIp, "192.168.0.10") { onChange(settings.copy(vacuumIp = it.trim())) }
        FieldRow("Токен", settings.vacuumToken, "32 символи", secret = true) { onChange(settings.copy(vacuumToken = it.trim())) }
        ChoiceRow("Модель", listOf("auto" to "Автоматично", "miot" to "Dreame, Mop 2 Pro", "roborock" to "Roborock"), settings.vacuumProto) {
            onChange(settings.copy(vacuumProto = it))
        }
        LinkRow(if (busy) "Перевіряю…" else "Перевірити зв'язок", result.ifBlank { null }, arrow = false, enabled = !busy && settings.vacuumIp.isNotBlank()) {
            busy = true; result = ""
            scope.launch {
                result = try { VacuumControl(ctx).run("status") } catch (t: Throwable) { "Помилка: ${t.message}" }
                busy = false
            }
        }
        MoreSection("Де взяти IP і токен") {
            NoteText("IP: у роутері або в Xiaomi Home → пристрій → Налаштування → Інформація про пристрій. Токен дістає утиліта Xiaomi-cloud-tokens-extractor.")
        }
    }
}

/** Налаштування → Система: копія, дані, журнал, перевірки. */
@Composable
internal fun ColumnScope.SystemPage(vm: AppListViewModel, settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    val ctx = LocalContext.current
    SettingsGroup("Резервна копія") { BackupRows() }
    SettingsGroup("Дані") {
        LinkRow("Оновити контакти", "Якщо новий контакт не знаходиться", arrow = false) {
            vm.loadContacts(); Toast.makeText(ctx, "Контакти оновлюються", Toast.LENGTH_SHORT).show()
        }
        var ask by remember { mutableStateOf(false) }
        LinkRow("Очистити історію команд", danger = true, arrow = false) { ask = true }
        if (ask) AnimatedAlertDialog(
            onDismissRequest = { ask = false }, containerColor = AppTheme.colors.surface,
            title = { Text("Очистити історію команд?", color = AppTheme.colors.textPrimary) },
            text = { Text("Її не можна буде повернути.", color = AppTheme.colors.textSecondary) },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); ask = false }) { Text("Очистити", color = AppTheme.colors.danger) } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Скасувати", color = AppTheme.colors.textSecondary) } }
        )
    }
    SettingsGroup("Відеошпалери") {
        ToggleRow("Пауза, коли екран вимкнено", settings.wpPauseOnScreenOff) { onChange(settings.copy(wpPauseOnScreenOff = it)) }
        ToggleRow("Пауза, коли мало заряду", settings.wpPauseOnLowBattery) { onChange(settings.copy(wpPauseOnLowBattery = it)) }
        ChoiceRow("Кадрів за секунду", listOf(15, 24, 30, 60).map { it to "$it" }, settings.wpFps) { onChange(settings.copy(wpFps = it)) }
    }
    SettingsGroup("Діагностика") {
        LinkRow("Надіслати журнал", "Пам'ять, процесор, помилки", arrow = false) { try { CrashDiagnostics.share(ctx) } catch (_: Throwable) {} }
        MoreSection("Перевірити Shizuku") { ShizukuCheck() }
        MoreSection("Перевірити Bluetooth") { BluetoothCheck() }
    }
}

@Composable
private fun BackupRows() {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("") }
    var askRestart by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) status = try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(BackupManager.export(ctx).toByteArray(Charsets.UTF_8)) }
            "Копію збережено"
        } catch (t: Throwable) { "Не збереглося: ${t.message}" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            status = "Відновлено розділів: ${BackupManager.import(ctx, text)}"
            askRestart = true
        } catch (t: Throwable) { status = "Не відновилося: ${t.message}" }
    }
    LinkRow("Зберегти копію", "Налаштування, макроси, нотатки, папки, розмови", arrow = false) {
        export.launch("dynamicai-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json")
    }
    LinkRow("Відновити з копії", arrow = false) { import.launch(arrayOf("application/json", "text/plain", "*/*")) }
    if (status.isNotBlank()) NoteText(status, AppTheme.colors.textPrimary)
    NoteText("У файлі є ключі й токени, тож нікому його не надсилайте.")
    if (askRestart) AnimatedAlertDialog(
        onDismissRequest = { askRestart = false }, containerColor = AppTheme.colors.surface,
        title = { Text("Копію відновлено", color = AppTheme.colors.textPrimary) },
        text = { Text("Перезапустіть лаунчер, щоб побачити зміни. Він відкриється знову сам.", color = AppTheme.colors.textSecondary) },
        confirmButton = { TextButton(onClick = { Process.killProcess(Process.myPid()) }) { Text("Перезапустити", color = AppTheme.colors.accent) } },
        dismissButton = { TextButton(onClick = { askRestart = false }) { Text("Пізніше", color = AppTheme.colors.textSecondary) } }
    )
}

@Composable
private fun ShizukuCheck() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val m = remember { ShizukuManager(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    var details by remember { mutableStateOf("") }
    val ok = remember(tick) { m.isShizukuAvailable() && m.hasPermission() }
    NoteText(
        remember(tick) {
            when {
                !m.isShizukuInstalled() -> "Shizuku не встановлено"
                !m.isShizukuAvailable() -> "Shizuku встановлено, але не запущено"
                !m.hasPermission() -> "Shizuku працює, але дозволу ще немає"
                else -> "Shizuku працює, дозвіл є (версія ${m.getShizukuVersion()})"
            }
        }, if (ok) AppTheme.colors.success else AppTheme.colors.warning
    )
    if (!ok) LinkRow("Запитати дозвіл", arrow = false) { details = m.requestPermission(tick); tick++ }
    LinkRow("Прочитати недавні застосунки", arrow = false) {
        tick++
        scope.launch {
            val list = m.getRecentTasks()
            details = "Знайдено: ${list.size}\n${m.lastDiagnostic}\n" + list.take(5).joinToString("\n") { "• ${it.label}" }
        }
    }
    if (details.isNotBlank()) NoteText(details)
}

@Composable
private fun BluetoothCheck() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val m = remember { BluetoothManager(ctx) }
    var name by remember { mutableStateOf("") }
    var granted by remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) }
    var info by remember { mutableStateOf(if (granted) m.getDiagnostic() else "") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r.values.all { it }
        if (granted) info = m.getDiagnostic()
    }
    if (!granted) {
        LinkRow("Надати дозвіл Bluetooth", arrow = false) { ask.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)) }
        return
    }
    NoteText(info)
    FieldRow("Назва пристрою", name, "Наприклад, Toyota") { name = it }
    LinkRow("Підключити", arrow = false, enabled = name.isNotBlank()) {
        scope.launch { info = (if (m.connect(name)) "Підключено" else "Не підключилося") + "\n" + m.getDiagnostic() }
    }
    LinkRow("Оновити стан", arrow = false) { info = m.getDiagnostic() }
}
