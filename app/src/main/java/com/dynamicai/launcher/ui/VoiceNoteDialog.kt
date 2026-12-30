package com.dynamicai.launcher.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.note.NoteItem
import com.dynamicai.launcher.suggestion.TaskSplitter
import com.dynamicai.launcher.ui.theme.AppTheme
import com.dynamicai.launcher.voice.OfflineSpeech

private const val BARS = 44

/** Диктування: системний розпізнавач зупиняється на кожній паузі, тож продовжуємо, доки людина не натисне «Стоп». */
private class Dictation(private val ctx: Context) {
    var text by mutableStateOf(""); private set
    var partial by mutableStateOf(""); private set
    var listening by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    val levels: SnapshotStateList<Float> = mutableStateListOf<Float>().apply { repeat(BARS) { add(0f) } }
    private var rec: SpeechRecognizer? = null
    private var silent = 0

    fun start() {
        problem = null
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { problem = "На телефоні немає розпізнавання мовлення"; return }
        silent = 0; listening = true
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).apply { setRecognitionListener(listener) }
        listen()
    }

    private fun listen() {
        rec?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uk-UA")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, OfflineSpeech.preferOffline(ctx))
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        })
    }

    fun stop() {
        listening = false
        keep(partial)          // те, що вже видно на екрані, не губимо
        rec?.destroy(); rec = null
    }

    /** Людина виправила текст руками — далі дописуємо вже до нього. */
    fun replace(s: String) { text = s.trim().trimEnd('.') }

    fun release() { listening = false; rec?.destroy(); rec = null }

    // Паузи стають межами речень: за ними потім діляться справи
    private fun keep(s: String) {
        val t = s.trim(); partial = ""
        if (t.isNotEmpty()) text = if (text.isEmpty()) t.replaceFirstChar { it.uppercase() } else "$text. ${t.replaceFirstChar { it.uppercase() }}"
    }

    private fun again() { if (listening) listen() }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rms: Float) { levels.removeAt(0); levels.add(((rms + 2f) / 12f).coerceIn(0f, 1f)) }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(r: Bundle?) { r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial = it } }
        override fun onResults(r: Bundle?) {
            if (!listening) return
            val s = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (s.isBlank()) silent++ else silent = 0
            keep(s.ifBlank { partial })
            if (silent >= 2) stop() else again()
        }
        override fun onError(e: Int) {
            if (!listening) return
            keep(partial)
            if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                if (++silent >= 2) stop() else again()
                return
            }
            stop()
            problem = when {
                OfflineSpeech.isMissingLanguage(e) -> OfflineSpeech.HINT
                e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Немає інтернету для розпізнавання. " + OfflineSpeech.HINT
                e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Немає доступу до мікрофона"
                else -> "Розпізнавання зупинилося (помилка $e). Спробуйте ще раз."
            }
        }
    }
}

/** Голосова нотатка: запис із живою хвилею → текст, який можна виправити → список справ. */
@Composable
fun VoiceNoteDialog(onDismiss: () -> Unit, onSave: (String, List<NoteItem>) -> Unit) {
    val ctx = LocalContext.current
    val c = AppTheme.colors
    val d = remember { Dictation(ctx) }
    var draft by remember { mutableStateOf("") }
    var asTasks by remember { mutableStateOf(true) }
    val skipped = remember { mutableStateListOf<String>() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) d.start() else onDismiss() }
    fun begin() { if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) d.start() else ask.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(Unit) { begin() }
    LaunchedEffect(d.text) { draft = d.text }
    DisposableEffect(Unit) { onDispose { d.release() } }
    val tasks = remember(draft, d.listening) { if (d.listening) emptyList() else TaskSplitter.split(draft) }

    AnimatedAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text(if (d.listening) "Слухаю…" else "Голосова нотатка", color = c.textPrimary, fontSize = 18.sp) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                if (d.listening) {
                    Text(
                        (draft + " " + d.partial).trim().ifEmpty { "Говоріть. Кожну справу — після короткої паузи." },
                        color = if (draft.isEmpty() && d.partial.isEmpty()) c.textMuted else c.textPrimary, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.fillMaxWidth()
                    )
                    Canvas(Modifier.fillMaxWidth().padding(vertical = 14.dp).height(44.dp)) {
                        val w = size.width / BARS
                        d.levels.forEachIndexed { i, v ->
                            val h = (3.dp.toPx() + (size.height - 3.dp.toPx()) * v)
                            drawRoundRect(c.accent.copy(alpha = 0.25f + 0.75f * i / BARS), Offset(i * w + w * 0.2f, (size.height - h) / 2), Size(w * 0.6f, h), CornerRadius(w * 0.3f))
                        }
                    }
                } else {
                    BasicTextField(
                        value = draft, onValueChange = { draft = it }, textStyle = TextStyle(color = c.textPrimary, fontSize = 15.sp, lineHeight = 21.sp), cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).background(c.textPrimary.copy(alpha = 0.07f)).padding(12.dp),
                        decorationBox = { inner -> if (draft.isEmpty()) Text("Нічого не розпізнано. Торкніться мікрофона.", color = c.textMuted, fontSize = 14.sp); inner() }
                    )
                    d.problem?.let { Text(it, color = c.warning, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp)) }
                    if (tasks.size > 1) {
                        ToggleRow("Зберегти списком справ", asTasks) { asTasks = it }
                        if (asTasks) tasks.forEach { t ->
                            CheckLine(t, t !in skipped, strike = false) { if (t in skipped) skipped.remove(t) else skipped.add(t) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Box(
                    Modifier.size(60.dp).clip(CircleShape).background(if (d.listening) c.danger else c.accent).clickable { if (d.listening) d.stop() else { if (draft != d.text) d.replace(draft); begin() } },
                    contentAlignment = Alignment.Center
                ) { Icon(if (d.listening) Icons.Default.Stop else Icons.Default.Mic, if (d.listening) "Зупинити" else "Додиктувати", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(28.dp)) }
            }
        },
        confirmButton = {
            if (!d.listening) TextButton(enabled = draft.isNotBlank(), onClick = {
                val items = if (asTasks && tasks.size > 1) tasks.filter { it !in skipped }.map { NoteItem(it) } else emptyList()
                onSave(draft.trim(), if (items.size > 1) items else emptyList()); onDismiss()
            }) { Text("Зберегти", color = if (draft.isNotBlank()) c.accent else c.textMuted, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати", color = c.textSecondary) } }
    )
}
