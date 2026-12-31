package com.dynamicai.launcher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynamicai.launcher.AppListViewModel
import com.dynamicai.launcher.Edition
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.llm.CloudLlm
import com.dynamicai.launcher.llm.LlmModel
import com.dynamicai.launcher.llm.CatalogRules
import com.dynamicai.launcher.llm.ModelCatalog
import com.dynamicai.launcher.llm.ModelDownloader
import com.dynamicai.launcher.llm.ModelRepository
import com.dynamicai.launcher.llm.PromptManager
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun engineLabel(m: LlmModel) = when (m.engine) { "mnn" -> "MNN"; "gguf" -> "llama.cpp"; else -> "LiteRT" }
private fun cleanName(m: LlmModel) = CatalogRules.withoutQuant(m.name.removePrefix("MNN "))

/** Один рядок для підзаголовка в меню налаштувань. */
internal fun modelSummary(settings: LauncherSettings, currentId: String, downloaded: Set<String>): String {
    val cloud = settings.cloudEnabled && CloudLlm.hasKey(settings)
    val local = if (Edition.CLOUD_ONLY) null else ModelRepository.AVAILABLE_MODELS.firstOrNull { it.id == currentId && it.id in downloaded }?.let(::cleanName)
    return listOfNotNull(local, if (cloud) "хмара" else null).joinToString(" + ").ifEmpty { "Не налаштовано" }
}

/** Налаштування → Модель ШІ: що працює зараз, завантажені моделі, хмара. */
@Composable
internal fun ColumnScope.ModelsPage(vm: AppListViewModel, settings: LauncherSettings, onChange: (LauncherSettings) -> Unit, actions: SettingsActions) {
    if (!Edition.CLOUD_ONLY) {
        val downloaded by vm.downloadedModelIds.collectAsStateWithLifecycle()
        val ready by vm.llmReady.collectAsStateWithLifecycle()
        val restarting by vm.llmRestarting.collectAsStateWithLifecycle()
        LaunchedWhileStarted { while (true) { vm.checkLlmReady(); delay(3000) } }
        val mine = remember(downloaded) { ModelRepository.AVAILABLE_MODELS.filter { it.id in downloaded } }

        SettingsGroup("На телефоні") {
            if (mine.isEmpty()) NoteText("Моделі ще немає. Завантажте одну — і асистент працюватиме без інтернету.")
            ModelList(vm, mine, downloaded)
            if (mine.any { it.id == vm.currentModelId }) {
                NoteText(
                    when {
                        restarting -> "Модель перезапускається…"
                        ready -> "Модель у пам'яті й готова відповідати"
                        else -> "Модель завантажиться в пам'ять із першим питанням"
                    },
                    if (ready && !restarting) AppTheme.colors.success else AppTheme.colors.textSecondary
                )
            }
            val catalog by ModelCatalog.status.collectAsStateWithLifecycle()
            LinkRow("Завантажити модель", if (catalog.fresh > 0) "Нових у каталозі: ${catalog.fresh}" else "Каталог з описами, оновлюється сам") { actions.openPage("models:catalog") }
            LinkRow("Точні параметри", "Прискорювач, пам'ять, промпти") { actions.openPage("models:advanced") }
        }
    }
    CloudGroup(settings, onChange)
}

@Composable
private fun CloudGroup(settings: LauncherSettings, onChange: (LauncherSettings) -> Unit) {
    SettingsGroup("Хмара") {
        if (!Edition.CLOUD_ONLY) {
            ToggleRow("Використовувати хмарну модель", settings.cloudEnabled, "Розумніша за локальну, потребує інтернету") {
                onChange(settings.copy(cloudEnabled = it))
            }
        }
        if (!settings.cloudEnabled) return@SettingsGroup
        if (!CloudLlm.hasKey(settings)) {
            NoteText(
                if (Edition.CLOUD_ONLY) "Без ключа асистент не відповідатиме. Безкоштовний ключ: aistudio.google.com/apikey"
                else "Потрібен ключ. Безкоштовний: aistudio.google.com/apikey", AppTheme.colors.warning
            )
        }
        if (!Edition.CLOUD_ONLY) {
            ChoiceRow("Коли питати хмару", listOf("auto" to "Складні питання", "always" to "Усі питання"), settings.cloudMode) {
                onChange(settings.copy(cloudMode = it))
            }
        }
        FieldRow("Ключ Gemini", settings.geminiKey, "AIza…", secret = true) { onChange(settings.copy(geminiKey = it.trim())) }

        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        LinkRow(if (busy) "Перевіряю…" else "Перевірити з'єднання", status.ifBlank { null }, arrow = false, enabled = !busy && CloudLlm.hasKey(settings)) {
            busy = true; status = ""
            scope.launch {
                status = try {
                    val r = CloudLlm.generate(settings, "Відповідай одним словом.", "Скажи слово: готово") { }
                    "Працює (${CloudLlm.lastProvider}): ${r.trim().take(40)}"
                } catch (e: Exception) { "Не вдалося: ${e.message ?: "невідома помилка"}".take(200) }
                busy = false
            }
        }
        MoreSection("Запасний ключ і назви моделей") {
            FieldRow("Ключ Groq (запасний)", settings.groqKey, "gsk_…", secret = true) { onChange(settings.copy(groqKey = it.trim())) }
            FieldRow("Модель Gemini", settings.geminiModel, "gemini-3.5-flash-lite") { onChange(settings.copy(geminiModel = it.trim())) }
            FieldRow("Модель Groq", settings.groqModel, "openai/gpt-oss-120b") { onChange(settings.copy(groqModel = it.trim())) }
        }
        NoteText(
            "У хмару йдуть питання, кілька останніх реплік і уривки знайдених сторінок. Контакти, нотатки, повідомлення й текст екрана " +
                "не надсилаються. На безкоштовному рівні Google може використовувати запити для покращення продуктів — не питайте там особистого."
        )
    }
}

/** Список моделей: дотик вибирає завантажену або відкриває опис нової. Спільний для всіх рушіїв. */
@Composable
private fun ModelList(vm: AppListViewModel, models: List<LlmModel>, downloaded: Set<String>) {
    var info by remember { mutableStateOf<LlmModel?>(null) }
    var toDelete by remember { mutableStateOf<LlmModel?>(null) }
    val progress by vm.downloadProgress.collectAsStateWithLifecycle()
    val c = AppTheme.colors
    models.forEach { m ->
        val has = m.id in downloaded
        val current = has && vm.currentModelId == m.id
        val mineNow = vm.downloadingModelId == m.id
        val loading = progress.takeIf { mineNow } as? ModelDownloader.Progress.Downloading
        val error = progress.takeIf { mineNow } as? ModelDownloader.Progress.Error
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = loading == null && !current) {
                    when {
                        has -> vm.setCurrentModel(m.id)
                        error != null || m.repo.isEmpty() -> startDownload(vm, m)
                        else -> info = m   // спершу опис і розмір, завантаження — кнопкою
                    }
                }
                .heightIn(min = 56.dp).padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (loading != null) {
                SpoolProgress(loading.percent, Modifier.size(64.dp, 52.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(cleanName(m), color = c.textPrimary, fontSize = 15.sp, lineHeight = 20.sp)
                when {
                    loading != null -> {
                        Text(
                            if (loading.totalMb > 0) "${loading.percent}% · ${loading.downloadedMb} з ${loading.totalMb} МБ" else "${loading.downloadedMb} МБ",
                            color = c.accent, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    error != null -> Text("Не завантажилось: ${error.message}. Торкніться, щоб повторити.", color = c.danger, fontSize = 12.sp, lineHeight = 16.sp)
                    else -> Text(
                        "${engineLabel(m)} · " + CatalogRules.quant(m.fileName).let { if (it.isEmpty() || m.engine == "mnn") "" else "$it · " } + "${formatModelSize(m.sizeBytes)}" + (if (current) " · вибрано" else "") +
                            (if (m.created.isNotEmpty()) " · ${shortDate(m.created)}" else "") + (if (!ModelCatalog.supported(m)) " · ще не підтримується" else ""),
                        color = if (current) c.success else c.textSecondary, fontSize = 12.sp
                    )
                }
            }
            if (current) Icon(Icons.Default.CheckCircle, contentDescription = "Вибрано", tint = c.success, modifier = Modifier.size(22.dp))
            if (!has && loading == null && ModelCatalog.isRecent(m)) Text(
                "нова", color = c.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.accent.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 3.dp)
            )
            if (m.repo.isNotEmpty()) IconButton(onClick = { info = m }) {
                Icon(Icons.Default.Info, contentDescription = "Про ${cleanName(m)}", tint = c.textMuted, modifier = Modifier.size(20.dp))
            }
            if (has) IconButton(onClick = { toDelete = m }) {
                Icon(Icons.Default.Delete, contentDescription = "Видалити ${cleanName(m)}", tint = c.textMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
    info?.let { m ->
        ModelInfoDialog(m, cleanName(m), downloaded = m.id in downloaded, busy = vm.downloadingModelId != null && progress is ModelDownloader.Progress.Downloading,
            onDownload = { startDownload(vm, m); info = null }) { info = null }
    }
    toDelete?.let { m ->
        AnimatedAlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = c.surface,
            title = { Text("Видалити модель?", color = c.textPrimary) },
            text = {
                Text(
                    "${cleanName(m)} звільнить ${formatModelSize(m.sizeBytes)}." +
                        if (vm.currentModelId == m.id) " Це вибрана модель: після видалення виберіть іншу." else "",
                    color = c.textSecondary
                )
            },
            confirmButton = { TextButton(onClick = { vm.deleteModel(m); toDelete = null }) { Text("Видалити", color = c.danger) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Скасувати", color = c.textSecondary) } }
        )
    }
}

/** Модель ШІ → Завантажити: каталог за рушіями й імпорт власного .gguf. */
@Composable
internal fun ColumnScope.ModelCatalogPage(vm: AppListViewModel) {
    val downloaded by vm.downloadedModelIds.collectAsStateWithLifecycle()
    var engine by rememberSaveable { mutableStateOf("litert") }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalog by ModelCatalog.status.collectAsStateWithLifecycle()
    val found by ModelCatalog.models.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { ModelCatalog.refreshIfOld(ctx) }
    // Лічильник «нові» гасне, коли сторінку закрили, — доти позначки ще видно
    DisposableEffect(Unit) { onDispose { ModelCatalog.markSeen(ctx) } }
    fun match(m: LlmModel) = m.engine == engine && (query.isBlank() || m.name.contains(query.trim(), ignoreCase = true))
    val extra = remember(found, engine, query) { ModelRepository.discovered().filter(::match) }
    val models = remember(downloaded, found, engine, query) { val ids = extra.map { it.id }.toSet(); ModelRepository.AVAILABLE_MODELS.filter { match(it) && it.id !in ids } }

    SettingsGroup {
        ChoiceRow("Рушій", listOf("litert" to "LiteRT", "gguf" to "llama.cpp", "mnn" to "MNN"), engine) { engine = it }
        NoteText(
            when (engine) {
                "gguf" -> "Рахує на процесорі. Підходить будь-який файл .gguf до 4B параметрів; Q4_0 швидший, Q4_K_M трохи точніший."
                "mnn" -> "Рахує на процесорі або відеочипі."
                else -> "Рахує на відеочипі або процесорі."
            }
        )
        if (engine == "gguf" && !vm.llm.ggufSupported) {
            NoteText("Процесор цього телефона не підтримує llama.cpp у цій збірці.", AppTheme.colors.danger)
        }
    }
    SettingsGroup {
        FieldRow("Пошук", query, "Назва моделі") { query = it }
        LinkRow(
            if (catalog.checking) "Шукаю нові моделі…" else "Оновити каталог",
            catalog.error ?: if (catalog.checkedAt > 0) "Перевірено ${android.text.format.DateUtils.getRelativeTimeSpanString(catalog.checkedAt)}" else "Ще не перевірявся",
            arrow = false, enabled = !catalog.checking
        ) { scope.launch { ModelCatalog.refresh(ctx) } }
    }
    if (models.isNotEmpty()) SettingsGroup("Перевірені") { ModelList(vm, models, downloaded) }
    if (extra.isNotEmpty()) SettingsGroup("Знайдені автоматично") {
        NoteText("Найновіші з Hugging Face, що підходять телефону за розміром. Ми їх не випробовували: деякі можуть не запуститися або погано знати українську.")
        ModelList(vm, extra, downloaded)
    }

    if (engine == "gguf") {
        val state by vm.ggufImport.collectAsStateWithLifecycle()
        val busy = state?.startsWith("Копіювання") == true
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importGguf(uri) }
        SettingsGroup("Свій файл") {
            LinkRow("Імпортувати .gguf", state ?: "З пам'яті телефона", arrow = false, enabled = !busy) {
                vm.clearGgufImport()
                picker.launch(arrayOf("*/*"))
            }
        }
    }
}

private fun startDownload(vm: AppListViewModel, m: LlmModel) {
    if (m.engine == "mnn") vm.downloadMnnModelById(m.id) else vm.downloadModel(m)
}

/** Модель ШІ → Точні параметри: усе, що звичайному користувачу міняти не треба. */
@Composable
internal fun ColumnScope.ModelAdvancedPage(vm: AppListViewModel, settings: LauncherSettings, onChange: (LauncherSettings) -> Unit, actions: SettingsActions) {
    val restarting by vm.llmRestarting.collectAsStateWithLifecycle()
    val ready by vm.llmReady.collectAsStateWithLifecycle()
    val status by vm.llmStatusText.collectAsStateWithLifecycle()

    SettingsGroup {
        NoteText("Зміни на цій сторінці подіють після перезапуску моделі.")
        LinkRow(if (restarting) "Перезапускаю…" else "Перезапустити модель", status.ifBlank { null }, arrow = false, enabled = !restarting) {
            vm.restartLlmEngine(clearGpuCache = false)
        }
    }

    SettingsGroup("Робота моделі") {
        ChoiceRow("Рахувати на", listOf("auto" to "Автоматично", "gpu" to "Відеочип", "cpu" to "Процесор"), settings.llmBackend) {
            onChange(settings.copy(llmBackend = it))
        }
        SliderRow("Вигадливість", settings.llmTemperature, listOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f), { "%.1f".format(it) }) {
            onChange(settings.copy(llmTemperature = it))
        }
        ChoiceRow("Найдовша відповідь, токенів", listOf(128, 256, 512, 1024).map { it to "$it" }, settings.maxResponseTokens) {
            onChange(settings.copy(maxResponseTokens = it))
        }
    }

    SettingsGroup("Пам'ять") {
        PickRow(
            "Вивантажувати після простою",
            listOf(1 to "1 хвилина", 3 to "3 хвилини", 15 to "15 хвилин", 60 to "1 година", 0 to "Ніколи"), settings.llmUnloadMinutes
        ) { onChange(settings.copy(llmUnloadMinutes = it)) }
        ToggleRow("Завантажувати під час старту", settings.llmPreload, "Перша відповідь швидша, але пам'ять зайнята відразу") {
            onChange(settings.copy(llmPreload = it))
        }
    }

    SettingsGroup("Рушії") {
        MoreSection("llama.cpp") {
            ChoiceRow("Потоки генерації", listOf(3, 4, 5, 6, 8).map { it to "$it" }, settings.llamaThreads, "5 — усі швидкі ядра Snapdragon 8 Gen 2") {
                onChange(settings.copy(llamaThreads = it))
            }
            ChoiceRow("Потоки обробки запиту", listOf(0 to "Так само", 5 to "5", 6 to "6", 8 to "8"), settings.llamaBatchThreads) {
                onChange(settings.copy(llamaBatchThreads = it))
            }
            ChoiceRow("Контекст, токенів", listOf(2048 to "2K", 4096 to "4K", 8192 to "8K"), settings.llamaContext) {
                onChange(settings.copy(llamaContext = it))
            }
            val info = if (ready && vm.currentModelId.startsWith("gguf-")) vm.llm.llamaInfo().trim() else ""
            if (info.isNotEmpty()) NoteText(info, AppTheme.colors.textMuted)
        }
        MoreSection("LiteRT") {
            NoteText("Якщо Gemma на відеочипі пише нісенітниці, спробуйте FLOAT32 і вимкніть MTP.")
            ChoiceRow("Точність", listOf("default" to "Типова", "float32" to "FLOAT32", "float16" to "FLOAT16"), settings.litertActivation) {
                onChange(settings.copy(litertActivation = it))
            }
            ChoiceRow("Прискорення MTP", listOf("default" to "Типово", "on" to "Увімкнено", "off" to "Вимкнено"), settings.litertMtp) {
                onChange(settings.copy(litertMtp = it))
            }
            ToggleRow("Окремий кеш для кожної комбінації", settings.litertSeparateCache) { onChange(settings.copy(litertSeparateCache = it)) }
            LinkRow("Очистити кеш відеочипа й перезапустити", arrow = false, danger = true, enabled = !restarting) { vm.restartLlmEngine(clearGpuCache = true) }
        }
        MoreSection("MNN") {
            LinkRow("Очистити кеш MNN", arrow = false, danger = true) { vm.clearMnnCache() }
        }
        MoreSection("Промпти") { PromptEditor() }
        if (ready) MoreSection("Перевірити модель") { ModelTest(actions.testLlm) }
    }
}

@Composable
private fun PromptEditor() {
    val ctx = LocalContext.current
    var mnn by remember { mutableStateOf(PromptManager.loadMnn(ctx)) }
    var litert by remember { mutableStateOf(PromptManager.loadLitert(ctx)) }
    var saved by remember { mutableStateOf(true) }
    NoteText("Інструкція для моделі. На місце {{question}} стане питання; службові теги рушій додає сам.")
    BigField("MNN і llama.cpp", mnn) { mnn = it; saved = false }
    BigField("LiteRT", litert) { litert = it; saved = false }
    LinkRow(if (saved) "Збережено" else "Зберегти промпти", arrow = false, enabled = !saved) {
        PromptManager.saveMnn(ctx, mnn); PromptManager.saveLitert(ctx, litert); saved = true
    }
}

@Composable
private fun BigField(title: String, value: String, onChange: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, color = AppTheme.colors.textPrimary, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        BasicTextField(
            value = value, onValueChange = onChange,
            textStyle = TextStyle(color = AppTheme.colors.textPrimary, fontSize = 13.sp, lineHeight = 18.sp),
            cursorBrush = SolidColor(AppTheme.colors.accent),
            modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp))
                .background(AppTheme.colors.textPrimary.copy(alpha = 0.07f)).padding(12.dp)
        )
    }
}

@Composable
private fun ModelTest(onTest: suspend (String) -> String?) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("Привіт! Хто ти?") }
    var answer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    FieldRow("Питання", query, "Напишіть питання") { query = it }
    LinkRow(if (busy) "Думаю…" else "Запитати", arrow = false, enabled = !busy && query.isNotBlank()) {
        busy = true; answer = ""
        scope.launch {
            answer = try { onTest(query) ?: "Порожня відповідь" } catch (t: Throwable) { "Помилка: ${t.message}" }
            busy = false
        }
    }
    if (answer.isNotBlank()) NoteText(answer, AppTheme.colors.textPrimary)
}
