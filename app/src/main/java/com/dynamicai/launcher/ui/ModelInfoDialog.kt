package com.dynamicai.launcher.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.llm.CatalogRules
import com.dynamicai.launcher.llm.LlmModel
import com.dynamicai.launcher.llm.ModelCatalog
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val UK = Locale("uk", "UA")
internal fun shortDate(iso: String): String = try { LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM", UK)) } catch (_: Exception) { iso }

/** Про модель: чи знає українську, чи вистачить пам'яті, ліцензія й опис автора з перекладом. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelInfoDialog(m: LlmModel, title: String, downloaded: Boolean, busy: Boolean, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = AppTheme.colors
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("dynamicai_runtime", Context.MODE_PRIVATE) }
    var card by remember(m.id) { mutableStateOf<ModelCatalog.Card?>(null) }
    var failed by remember(m.id) { mutableStateOf(false) }
    var translated by remember(m.id) { mutableStateOf<String?>(null) }
    var translating by remember { mutableStateOf(false) }
    var translateFailed by remember { mutableStateOf(false) }
    fun translate(text: String) = scope.launch {
        translating = true; translateFailed = false
        translated = ModelCatalog.toUkrainian(ctx, text)
        translating = false; translateFailed = translated == null
        // Один раз попросили — надалі перекладаємо одразу
        if (translated != null) prefs.edit().putBoolean("translate_cards", true).apply()
    }
    LaunchedEffect(m.id) {
        try { card = ModelCatalog.card(m.repo).also { if (prefs.getBoolean("translate_cards", false)) translate(it.text) } }
        catch (e: CancellationException) { throw e } catch (_: Throwable) { failed = true }
    }
    val ramGb = remember { ActivityManager.MemoryInfo().also { (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem / 1e9 }
    val supported = ModelCatalog.supported(m)

    AnimatedAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text(title, color = c.textPrimary, fontSize = 18.sp, lineHeight = 23.sp) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(formatModelSize(m.sizeBytes), c.textSecondary)
                    CatalogRules.quant(m.fileName).let { q ->
                        if (q.isNotEmpty() && m.engine != "mnn") Badge(q + if (q.endsWith("Q4_0")) " · швидша" else if (q == "Q4_K_M") " · точніша" else "", c.textSecondary)
                    }
                    if (m.created.isNotEmpty()) Badge(shortDate(m.created) + " " + m.created.take(4), c.textSecondary)
                    if (m.downloads > 0) Badge("%,d завантажень".format(UK, m.downloads), c.textSecondary)
                    card?.let { k ->
                        when (k.ukrainian) {
                            true -> Badge("Українська: є", c.success)
                            false -> Badge("Українську автор не заявляє", c.warning)
                            null -> Badge("Про українську не сказано", c.textSecondary)
                        }
                        if (k.license.isNotEmpty()) Badge("Ліцензія: ${k.license}", c.textSecondary)
                    }
                    // Модель, кеш і сама система разом: понад ~40% пам'яті телефон починає закривати застосунки
                    if (m.sizeBytes / 1e9 > ramGb * 0.4) Badge("Може забракнути пам'яті", c.warning)
                }
                if (!supported) Text("Потрібен LiteRT-LM ${m.needs}, а в цій версії лаунчера ${ModelCatalog.LITERT_VERSION}. Модель запрацює після оновлення лаунчера.",
                    color = c.warning, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
                Spacer(Modifier.height(12.dp))
                val k = card
                when {
                    failed -> Text("Опис не завантажився. Перевірте інтернет.", color = c.textSecondary, fontSize = 14.sp)
                    k == null -> Text("Завантажую опис…", color = c.textMuted, fontSize = 14.sp)
                    else -> {
                        val text = translated ?: k.text
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Link(if (translating) "Перекладаю…" else if (translated != null) "Показати оригінал" else "Перекласти українською") {
                                if (!translating) { if (translated != null) translated = null else translate(k.text) }
                            }
                            Link("Сторінка моделі") { try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(k.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {} }
                        }
                        if (translateFailed) Text("Не вдалося перекласти: потрібен інтернет, щоб один раз завантажити словник.", color = c.warning, fontSize = 12.sp, lineHeight = 16.sp)
                        if (translated != null) Text("Машинний переклад", color = c.textMuted, fontSize = 11.sp)
                        text.lines().forEach { l ->
                            when {
                                l.isEmpty() -> Spacer(Modifier.height(8.dp))
                                l.startsWith("# ") -> Text(l.drop(2), color = c.textPrimary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                                else -> Text(l, color = c.textSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!downloaded) TextButton(onClick = onDownload, enabled = supported && !busy) {
                Text(if (busy) "Уже йде завантаження" else "Завантажити", color = if (supported && !busy) c.accent else c.textMuted, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрити", color = c.textSecondary) } }
    )
}

@Composable
private fun Badge(text: String, color: Color) =
    Text(text, color = color, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 5.dp))

@Composable
private fun Link(text: String, onClick: () -> Unit) =
    Text(text, color = AppTheme.colors.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp))
