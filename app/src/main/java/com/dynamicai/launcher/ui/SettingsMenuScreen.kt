package com.dynamicai.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.Edition
import com.dynamicai.launcher.ui.theme.AppDims
import com.dynamicai.launcher.ui.theme.AppTheme

/** Сторінки налаштувань: "розділ" або "розділ:підсторінка". «Назад» веде на рівень вище. */
internal object SettingsNav {
    fun parent(page: String?): String? = page?.takeIf { ':' in it }?.substringBefore(':')
    fun depth(page: String?): Int = when { page == null -> 0; ':' in page -> 2; else -> 1 }
    fun title(page: String): String = when (page) {
        "assistant" -> "Асистент"
        "models" -> if (Edition.CLOUD_ONLY) "Хмарна модель" else "Модель ШІ"
        "models:catalog" -> "Завантажити модель"
        "models:advanced" -> "Точні параметри"
        "look" -> "Вигляд"
        "look:grid" -> "Розміри й відступи"
        "home" -> "Головний екран"
        "home:dock" -> "Плаваючий док"
        "tools" -> "Інструменти"
        "tools:battery" -> "Батарея"
        "tools:defaults" -> "Застосунки за замовчуванням"
        "tools:vacuum" -> "Робот-пилосос"
        "tools:car" -> "Авто"
        "permissions" -> "Дозволи"
        "system" -> "Система"
        else -> "Налаштування"
    }
}

/** Що можна знайти пошуком: назва, сторінка, слова-підказки. */
private data class Entry(val title: String, val page: String, val keywords: String = "")

private val ENTRIES: List<Entry> = listOf(
    Entry("Персонаж і острів", "assistant", "куля орб оверлей плаваючий сповіщення"),
    Entry("Мова й стиль відповіді", "assistant", "українська english коротко"),
    Entry("Пошук в інтернеті", "assistant", "вікіпедія автопошук"),
    Entry("Озвучення відповідей", "assistant", "голос tts швидкість тон говорити"),
    Entry("Ранковий брифінг", "assistant", "ранок будильник пробудження"),
    Entry("Швидкі команди, режим агента", "assistant", "агент команди llm"),
    Entry("Хмарна модель: ключі Gemini і Groq", "models", "хмара api ключ gemini groq"),
    Entry("Тема телефона (Nubia Themes)", "look", "теми nubia themes годинник шпалери значки миттєво застосувати"),
    Entry("Тема й колір", "look", "темна світла amoled океан material you акцент"),
    Entry("Фото на фоні, розмиття", "look", "фон шпалери затемнення"),
    Entry("Відеошпалери", "look", "шпалери відео"),
    Entry("Розмір і форма іконок", "look", "іконки назви підписи шрифт оновити тема"),
    Entry("Відступи сітки й дока", "look:grid", "сітка заокруглення прозорість"),
    Entry("Анімації", "look", "швидкість аврора паралакс"),
    Entry("Застосунки в доку", "home", "док"),
    Entry("Папки", "home", "папки"),
    Entry("Приховані застосунки", "home", "сховати"),
    Entry("Рядок пошуку, кнопка недавніх", "home", "recent пошук"),
    Entry("Стиль годинника, точкові цифри", "home", "табло стрічка точки ресурси час"),
    Entry("Погода", "home", "місто gps температура"),
    Entry("Жести", "home", "свайп подвійний тап макрос"),
    Entry("Режим однієї руки, нічний годинник", "home", "ніч"),
    Entry("Плаваючий док", "home:dock", "оверлей риска край"),
    Entry("Макроси", "tools", "автоматизація"),
    Entry("Нотатки", "tools", "записки"),
    Entry("Батарея", "tools:battery", "зарядка швидкість струм розхід витрати програм ємність battery"),
    Entry("Браузер, музика, пошта, карти", "tools:defaults", "за замовчуванням телефон sms камера"),
    Entry("Підказки пошуку, OperaFast", "tools", "закладки історія інтернет"),
    Entry("Робот-пилосос", "tools:vacuum", "xiaomi dreame roborock токен"),
    Entry("Авто", "tools:car", "bluetooth машина музика"),
    Entry("Модулі", "tools", "wild rift ocr переклад"),
    Entry("Дозволи", "permissions", "доступ мікрофон контакти сповіщення shizuku"),
    Entry("Резервна копія", "system", "експорт імпорт"),
    Entry("Пауза й частота відеошпалер", "system", "fps батарея кадри"),
    Entry("Журнал", "system", "лог пам'ять помилки"),
    Entry("Контакти й історія", "system", "очистити оновити"),
    Entry("Перевірка Shizuku і Bluetooth", "system", "adb діагностика")
) + if (Edition.CLOUD_ONLY) emptyList() else listOf(
    Entry("Вибрати або завантажити модель", "models", "gemma qwen llm mnn litert gguf"),
    Entry("Каталог моделей, нові моделі", "models:catalog", "завантажити hugging face опис"),
    Entry("Імпорт GGUF", "models:catalog", "llama.cpp файл"),
    Entry("GPU чи CPU, потоки, контекст", "models:advanced", "backend прискорювач температура llama"),
    Entry("Коли вивантажувати модель", "models:advanced", "пам'ять простій старт"),
    Entry("Промпти", "models:advanced", "інструкція шаблон prompt")
)

@Composable
fun SettingsMenuScreen(
    onCategorySelected: (String) -> Unit,
    onClose: () -> Unit,
    versionName: String,
    modelSummary: String,
    backgroundAlpha: Float = 0.8f
) {
    val c = AppTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(c.backdropStart.copy(alpha = backgroundAlpha))
            .statusBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Налаштування", color = c.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            GlassCloseButton(onClick = onClose)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDims.radiusM))
                .background(c.textPrimary.copy(alpha = 0.08f)).heightIn(min = 48.dp)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Знайти налаштування", color = c.textMuted, fontSize = 15.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = c.textPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(c.accent), modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) GlassCloseButton(onClick = { query = "" })
        }

        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            val found = remember(q) {
                ENTRIES.filter { it.title.lowercase().contains(q) || it.keywords.contains(q) || SettingsNav.title(it.page).lowercase().contains(q) }
            }
            SettingsGroup {
                if (found.isEmpty()) NoteText("Нічого не знайдено")
                found.forEach { e -> LinkRow(e.title, SettingsNav.title(e.page)) { onCategorySelected(e.page) } }
            }
        } else {
            SettingsGroup {
                LinkRow("Асистент", "Персонаж, голос, відповіді", Icons.Default.Face, c.accent) { onCategorySelected("assistant") }
                LinkRow(SettingsNav.title("models"), modelSummary, Icons.Default.Star, c.purple) { onCategorySelected("models") }
            }
            SettingsGroup {
                LinkRow("Вигляд", "Тема, фон, іконки, анімації", Icons.Default.Edit, c.pink) { onCategorySelected("look") }
                LinkRow("Головний екран", "Док, папки, погода, жести", Icons.Default.Home, c.success) { onCategorySelected("home") }
            }
            SettingsGroup {
                LinkRow("Інструменти", "Макроси, нотатки, батарея, авто", Icons.Default.Build, c.warning) { onCategorySelected("tools") }
                LinkRow("Дозволи", "Що надано і чого бракує", Icons.Default.Lock, c.accentDark) { onCategorySelected("permissions") }
                LinkRow("Система", "Резервна копія, журнал, перевірка", Icons.Default.Settings, c.textSecondary) { onCategorySelected("system") }
            }
            Text("DynamicAI $versionName", color = c.textMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 16.dp))
        }
        Spacer(Modifier.navigationBarsPadding().height(32.dp))
    }
}
