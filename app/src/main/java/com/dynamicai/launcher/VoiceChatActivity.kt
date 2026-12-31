package com.dynamicai.launcher

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import com.dynamicai.launcher.ui.AnimatedAlertDialog
import android.content.Context
import com.dynamicai.launcher.ui.theme.AppTheme
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import com.dynamicai.launcher.overlay.BuddyMood
import com.dynamicai.launcher.overlay.OrbBuddy
import com.dynamicai.launcher.suggestion.EventParser
import com.dynamicai.launcher.suggestion.ParsedEvent
import com.dynamicai.launcher.ui.AnswerSteps
import com.dynamicai.launcher.ui.ChatWelcome
import com.dynamicai.launcher.ui.EventCardState
import com.dynamicai.launcher.ui.LiveBubble
import com.dynamicai.launcher.ui.MicWave
import com.dynamicai.launcher.ui.MicWaveBars
import com.dynamicai.launcher.ui.SmartEventCard
import com.dynamicai.launcher.ui.eventWhen
import com.dynamicai.launcher.ui.inputGlow
import com.dynamicai.launcher.ui.rememberEventHighlight
import com.dynamicai.launcher.ui.stateGlow
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dynamicai.launcher.ui.GlassCloseButton
import com.dynamicai.launcher.ui.theme.AppDims
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import com.dynamicai.launcher.overlay.ChatMessage
import com.dynamicai.launcher.overlay.ChatHistoryManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.math.sin
import android.content.ClipData
import android.content.ClipboardManager
import android.media.AudioManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.dynamicai.launcher.llm.ChatEngine
import com.dynamicai.launcher.llm.ModelRepository
import com.dynamicai.launcher.ui.ChatArchiveScreen
import com.dynamicai.launcher.ui.theme.AppColors
import com.dynamicai.launcher.ui.theme.StoredAppTheme
import com.dynamicai.launcher.voice.OfflineSpeech
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay

class VoiceChatActivity : ComponentActivity() {
    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, R.anim.screen_out)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Плавна поява екрана: проявлення з легким збільшенням
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.screen_in, R.anim.screen_hold)
        enableEdgeToEdge()
        // Вмикаємо апаратне придушення відлуння (AEC)
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        } catch (_: Throwable) {}

        val askText = intent?.getStringExtra("ask")
        val imagePath = intent?.getStringExtra("image_path")
        setContent {
            val vm: AppListViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            StoredAppTheme {
                VoiceChatScreen(vm = vm, onClose = { finish() }, initialQuery = askText, initialImagePath = imagePath)
            }
        }
    }
}

@Composable
fun VoiceChatScreen(vm: AppListViewModel, onClose: () -> Unit, initialQuery: String? = null, initialImagePath: String? = null) {
    val ctx = LocalContext.current
    val messages = ChatHistoryManager.history
    var voiceState by remember { mutableStateOf(VoiceState.LISTENING) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val shouldListen = remember { mutableStateOf(true) }
    var lastSentText by remember { mutableStateOf("") }
    var lastSentAt by remember { mutableStateOf(0L) }

    fun stopListening() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
        } catch (_: Exception) {}
    }

    var activeJob by remember { mutableStateOf<Job?>(null) }
    // Зображення, додане до наступного питання (з галереї або через «Поділитися»)
    var pendingImage by remember { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(initialImagePath) {
        if (!initialImagePath.isNullOrBlank()) {
            pendingImage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try { java.io.File(initialImagePath).readBytes() } catch (_: Throwable) { null }
            }
        }
    }
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) scope.launch {
            pendingImage = com.dynamicai.launcher.llm.ImageInput.loadJpeg(ctx, uri)
            if (pendingImage == null) Toast.makeText(ctx, "Не вдалося прочитати зображення", Toast.LENGTH_SHORT).show()
        }
    }
    var showClearDialog by remember { mutableStateOf(false) }
    var showArchive by remember { mutableStateOf(false) }
    val wave = remember { MicWave() }
    var heard by remember { mutableStateOf("") }          // те, що розпізнавач чує просто зараз
    val steps = remember { mutableStateListOf<String>() }  // «шукаю → читаю → пишу»
    var live by remember { mutableStateOf("") }            // відповідь, поки вона пишеться
    var offered by remember { mutableStateOf<ParsedEvent?>(null) }
    val greeting = remember { listOf("Чим допомогти?", "Слухаю вас", "Що робимо?").random() }
    fun parseEvent(t: String) = EventParser.parse(t, java.time.LocalDateTime.now(), vm.contacts.value.map { it.name })
        ?.takeIf { it.reminder || !vm.isCommand(t) }

    // «Знову слухаємо» має справді вмикати мікрофон, а не лише міняти напис. startListening оголошено нижче
    val resumeMic = remember { arrayOf<() -> Unit>({}) }
    fun changeState(st: VoiceState) {
        if (st != VoiceState.LISTENING) { voiceState = st; return }
        MainScope().launch {   // озвучення повідомляє про кінець зі свого потоку, а розпізнавач живе лише на головному
            if (shouldListen.value) { voiceState = VoiceState.LISTENING; resumeMic[0]() } else voiceState = VoiceState.IDLE
        }
    }

    /** Відправляє запит моделі. addUserMessage=false — для повтору останнього запиту. */
    fun sendQuery(text: String, addUserMessage: Boolean = true) {
        // Є додане зображення — питання йде до хмарної моделі із зором
        val image = pendingImage
        if (image != null) {
            pendingImage = null
            val question = text.ifBlank { "Що на цьому зображенні?" }
            ChatHistoryManager.addMessage("user", "🖼 $question")
            activeJob = scope.launch {
                voiceState = VoiceState.THINKING
                stopListening()
                steps.clear(); steps.add("Дивлюся на зображення…")
                val r = try { vm.chatEngine.visionAnswer(question, image) } finally { steps.clear() }
                val failed = r.startsWith("Помилка") || r.startsWith("Щоб аналізувати")
                if (failed) {
                    ChatHistoryManager.addMessage("error", r)
                    changeState(VoiceState.LISTENING)
                } else {
                    val reply = limitAnswer(r, 700)
                    ChatHistoryManager.addMessage("assistant", reply)
                    voiceState = VoiceState.SPEAKING
                    vm.tts.speakWithCallback(reply) {
                        MainScope().launch { delay(400); changeState(VoiceState.LISTENING) }
                    }
                }
            }
            return
        }
        if (text.isBlank()) return
        // Подвійний виклик (напр. розпізнавач віддав результат двічі) — ігноруємо
        val now = System.currentTimeMillis()
        if (addUserMessage && text == lastSentText && now - lastSentAt < 2000) return
        if (addUserMessage) { lastSentText = text; lastSentAt = now }
        if (addUserMessage) ChatHistoryManager.addMessage("user", text)
        heard = ""; live = ""; steps.clear()
        // «Нагадай купити хліб завтра о 9»: точний час відомий, тож модель не потрібна
        val event = parseEvent(text)
        if (event != null && event.reminder && !vm.isCommand(text)) {
            val at = event.start.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val reply = if (at <= now) "Цей час уже минув. Скажіть інший." else {
                com.dynamicai.launcher.alarm.Reminders.schedule(ctx, event.title, at)
                "Нагадаю ${eventWhen(event)}: ${event.title}"
            }
            ChatHistoryManager.addMessage("assistant", reply)
            stopListening()
            voiceState = VoiceState.SPEAKING
            vm.tts.speakWithCallback(reply) { MainScope().launch { delay(400); changeState(VoiceState.LISTENING) } }
            return
        }
        offered = event?.takeIf { !it.allDay }
        val historyStr = ChatHistoryManager.currentTopic()
            .dropLast(1).takeLast(16)
            .joinToString("\n") { msg ->
                val body = msg.content.substringBefore(ChatEngine.SOURCES_TAG).trim()
                if (msg.role == "user") "Користувач: $body" else "Асистент: $body"
            }
        activeJob = processQuery(
            text, historyStr, vm, scope,
            { changeState(it) },
            { m ->
                if (m.role == "status") {
                    // «Думаю» — лише поки не відомо, що саме робиться
                    if (steps.size == 1 && steps[0] == THINKING) steps.clear()
                    if (steps.lastOrNull() != m.content) steps.add(m.content)
                } else {
                    steps.clear(); live = ""
                    ChatHistoryManager.addMessage(m.role, m.content, m.action)
                }
            },
            { stopListening() },
            { piece -> live = visibleAnswer(piece) }
        )
    }

    fun startListening() {
        if (!shouldListen.value) return
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { shouldListen.value = false; voiceState = VoiceState.IDLE; return }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { voiceState = VoiceState.LISTENING; heard = "" }
                override fun onBeginningOfSpeech() {
                    if (voiceState == VoiceState.SPEAKING) {
                        vm.tts.stop()
                        voiceState = VoiceState.LISTENING
                    }
                }
                override fun onRmsChanged(rmsdB: Float) { wave.push(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    voiceState = VoiceState.IDLE
                    heard = ""; wave.clear()
                    if (OfflineSpeech.isMissingLanguage(error) || error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) shouldListen.value = false
                    if (OfflineSpeech.isMissingLanguage(error)) {
                        Toast.makeText(ctx, OfflineSpeech.HINT, Toast.LENGTH_LONG).show()
                        return
                    }
                    // Перезапускаємо мікрофон ТІЛЬКИ якщо екран активний
                    if (shouldListen.value) {
                        Handler(Looper.getMainLooper()).postDelayed({
                            if (shouldListen.value && voiceState == VoiceState.IDLE) {
                                try { startListening() } catch (_: Exception) {}
                            }
                        }, 1500)
                    }
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    heard = ""; wave.clear()
                    if (text.isNotBlank()) {
                        sendQuery(text)
                    } else {
                        voiceState = VoiceState.IDLE
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard = it }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uk-UA")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, OfflineSpeech.preferOffline(ctx))
        }
        recognizer?.startListening(intent)
    }

    SideEffect { resumeMic[0] = { startListening() } }

    fun muteMic() {
        shouldListen.value = false
        stopListening(); heard = ""; wave.clear()
        if (voiceState == VoiceState.LISTENING) voiceState = VoiceState.IDLE
    }

    /** Зупиняє очікування відповіді та озвучення. Нативна генерація дописується у фоні, але результат відкидається. */
    fun stopGeneration() {
        activeJob?.cancel()
        activeJob = null
        vm.tts.stop()
        // Написане до зупинки лишаємо на екрані
        if (live.isNotBlank()) ChatHistoryManager.addMessage("assistant", live.trim())
        steps.clear(); live = ""
        changeState(VoiceState.LISTENING)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    shouldListen.value = true
                    startListening()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    shouldListen.value = false
                    try {
                        recognizer?.stopListening()
                        recognizer?.cancel()
                    } catch (_: Exception) {}
                }
                Lifecycle.Event.ON_DESTROY -> {
                    shouldListen.value = false
                    try { recognizer?.destroy() } catch (_: Exception) {}
                    recognizer = null
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            shouldListen.value = false
            try { recognizer?.destroy() } catch (_: Exception) {}
            recognizer = null
        }
    }

    LaunchedEffect(Unit) { 
        ChatHistoryManager.init(ctx)  // історія переживає закриття екрана
        vm.tts // прогрів
        if (!initialQuery.isNullOrBlank()) {
            sendQuery(initialQuery)
        } else if (messages.isEmpty()) {
            // Говоримо привітання і ТІЛЬКИ ПОТІМ вмикаємо мікрофон
            vm.tts.speakWithCallback(greeting) {
                if (shouldListen.value) startListening()
            }
        } else {
            if (shouldListen.value) startListening()
        }
    }

    val c = AppTheme.colors
    val visible = messages.filter { it.role != "status" }
    val busy = voiceState == VoiceState.THINKING || voiceState == VoiceState.SPEAKING || steps.isNotEmpty()
    val empty = visible.isEmpty() && steps.isEmpty() && live.isEmpty()
    val maxBubble = (LocalConfiguration.current.screenWidthDp * 0.82f).dp
    // Між фразами розпізнавач на мить зупиняється й стартує знову — для людини це все ще «слухаю»
    val micOn = shouldListen.value && (voiceState == VoiceState.LISTENING || voiceState == VoiceState.IDLE)
    val glow = animateColorAsState(stateColor(if (micOn) VoiceState.LISTENING else voiceState, c), tween(900), label = "chatGlow")
    val typed = remember(query) { if (query.isBlank()) null else parseEvent(query) }
    val card = typed?.takeIf { !it.allDay || it.reminder } ?: offered
    val cardState = remember { EventCardState() }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val send: () -> Unit = {
        if (query.isNotBlank() || pendingImage != null) { val q = query; query = ""; sendQuery(q) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.backdropEnd).stateGlow { glow.value }.systemBarsPadding().imePadding()) {
        val headerH = 56.dp
        Column(Modifier.fillMaxSize().padding(horizontal = AppDims.spaceL)) {
            Row(Modifier.fillMaxWidth().height(headerH), verticalAlignment = Alignment.CenterVertically) {
                // Місце персонажа: сам він — окремий шар і переїжджає сюди з центру
                val lead by animateDpAsState(if (empty) 0.dp else 52.dp, spring(dampingRatio = 0.85f, stiffness = 260f), label = "lead")
                Spacer(Modifier.width(lead))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            steps.isNotEmpty() || voiceState == VoiceState.THINKING -> "Думаю"
                            voiceState == VoiceState.SPEAKING -> "Говорю"
                            micOn -> "Слухаю"
                            else -> "Асистент"
                        }, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                    )
                    ModelChip(vm)
                }
                HeaderIcon(Icons.Default.History, "Історія розмов") { showArchive = true }
                if (visible.isNotEmpty()) HeaderIcon(Icons.Default.AddComment, "Нова розмова") { showClearDialog = true }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    HeaderIcon(Icons.Default.MoreVert, "Ще") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Пошук в інтернеті") }, onClick = { menu = false; try { ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH)) } catch (_: Throwable) {} })
                        DropdownMenuItem(text = { Text("AI-центр") }, onClick = { menu = false; ctx.startActivity(Intent(ctx, AiHubActivity::class.java)) })
                        DropdownMenuItem(text = { Text("Wild Rift") }, onClick = { menu = false; ctx.startActivity(Intent(ctx, WildRiftAdvisorActivity::class.java)) })
                    }
                }
                GlassCloseButton(onClick = onClose)
            }

            if (showClearDialog) {
                AnimatedAlertDialog(
                    onDismissRequest = { showClearDialog = false },
                    containerColor = AppTheme.colors.surface,
                    title = { Text("Нова розмова?", color = AppTheme.colors.textPrimary) },
                    text = {
                        Text(
                            "«Нова тема» лишає розмову на екрані, але асистент забуває попередній контекст. " +
                                "«Нова розмова» зберігає поточну в історії (🕘) й очищує екран.",
                            color = AppTheme.colors.textSecondary
                        )
                    },
                    confirmButton = {
                        Row {
                            TextButton(onClick = { stopGeneration(); ChatHistoryManager.markTopic(); showClearDialog = false }) {
                                Text("Нова тема", color = AppTheme.colors.accent)
                            }
                            TextButton(onClick = { stopGeneration(); ChatHistoryManager.clear(); showClearDialog = false }) {
                                Text("Нова розмова", color = AppTheme.colors.accent)
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearDialog = false }) {
                            Text("Скасувати", color = AppTheme.colors.textSecondary)
                        }
                    }
                )
            }


            // Нове питання піднімається вгору екрана, а відповідь росте під ним, тож її видно з першого рядка.
            // Останнє питання з відповіддю — один елемент списку заввишки щонайменше з екран, інакше йому не було б куди піднятися
            val turnStart = visible.indexOfLast { it.role == "user" }
            val lastItem = if (turnStart >= 0) turnStart else visible.size - 1 + (if (steps.isNotEmpty() || live.isNotEmpty()) 1 else 0)
            var follow by remember { mutableStateOf(false) }      // натиснули «вниз» — ідемо за текстом, що пишеться
            var opened by remember { mutableStateOf(false) }
            LaunchedEffect(lastItem, visible.getOrNull(turnStart)) {
                follow = false
                if (lastItem >= 0) { if (opened) listState.animateScrollToItem(lastItem) else listState.scrollToItem(lastItem) }
                opened = true
            }
            LaunchedEffect(live.length / 24, visible.size) { if (follow && !listState.isScrollInProgress && lastItem >= 0) listState.scrollToItem(lastItem, 1_000_000) }
            val dragged by listState.interactionSource.collectIsDraggedAsState()
            LaunchedEffect(dragged) { if (dragged) follow = false }

            if (empty) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height((this@BoxWithConstraints.maxHeight * 0.10f) + BIG_BUDDY + 20.dp - headerH / 2))
                    ChatWelcome(greeting, onIdea = { idea -> if (idea.endsWith(' ')) query = idea else sendQuery(idea) })
                }
            } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val screen = maxHeight
                val entry: @Composable (ChatMessage) -> Unit = { msg ->
                    if (msg.role == "topic") {
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).height(1.dp).background(AppTheme.colors.glassBorder))
                            Text("  нова тема  ", color = AppTheme.colors.textSecondary, fontSize = 11.sp)
                            Box(Modifier.weight(1f).height(1.dp).background(AppTheme.colors.glassBorder))
                        }
                    } else MessageBubble(msg, maxBubble) { action ->
                        when (action) {
                            "restart" -> vm.restartLlmEngine()
                            "retry" -> messages.lastOrNull { it.role == "user" }?.let { last ->
                                ChatHistoryManager.history.removeAll { it.role == "error" }
                                sendQuery(last.content, addUserMessage = false)
                            }
                        }
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(AppDims.spaceS)) {
                    items(if (turnStart >= 0) visible.take(turnStart) else visible) { msg -> Box(Modifier.fillMaxWidth()) { entry(msg) } }
                    if (turnStart >= 0) item(key = "turn$turnStart") {
                        Column(Modifier.fillMaxWidth().heightIn(min = screen), verticalArrangement = Arrangement.spacedBy(AppDims.spaceS)) {
                            visible.drop(turnStart).forEachIndexed { i, msg ->
                                key(i) {
                                    // Відповідь щойно була на екрані, поки писалась, тож проявляється лише наполовину
                                    val shown = remember { Animatable(if (i == 0) 0f else 0.5f) }
                                    LaunchedEffect(Unit) { shown.animateTo(1f, tween(260)) }
                                    Box(Modifier.fillMaxWidth().graphicsLayer { alpha = shown.value }) { entry(msg) }
                                }
                            }
                            if (live.isNotEmpty()) LiveBubble(live) else if (steps.isNotEmpty()) AnswerSteps(steps)
                        }
                    } else {
                        if (steps.isNotEmpty() && live.isEmpty()) item(key = "steps") { AnswerSteps(steps) }
                        if (live.isNotEmpty()) item(key = "live") { LiveBubble(live) }
                    }
                }
                val more by remember { derivedStateOf { listState.canScrollForward && !listState.isScrollInProgress } }
                androidx.compose.animation.AnimatedVisibility(
                    more && !follow, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
                    enter = androidx.compose.animation.fadeIn(tween(180)), exit = androidx.compose.animation.fadeOut(tween(120))
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(c.surface).border(1.dp, c.glassBorder, CircleShape)
                            .clickable { follow = true; scope.launch { listState.animateScrollToItem(lastItem.coerceAtLeast(0), 1_000_000) } },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.KeyboardArrowDown, "До кінця розмови", tint = c.textPrimary, modifier = Modifier.size(22.dp)) }
                }
            }

            Spacer(Modifier.height(AppDims.spaceS))
            if (card != null) SmartEventCard(card, cardState, onDone = { offered = null; if (typed != null) query = "" })
            // Додане зображення: наступне питання (текстом або голосом) буде про нього
            pendingImage?.let { img ->
                val thumb = remember(img) {
                    try { android.graphics.BitmapFactory.decodeByteArray(img, 0, img.size)?.asImageBitmap() } catch (_: Throwable) { null }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = AppDims.spaceS)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppTheme.colors.glassBackground)
                        .border(1.dp, AppTheme.colors.glassBorder, RoundedCornerShape(16.dp))
                        .padding(AppDims.spaceS),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (thumb != null) {
                        androidx.compose.foundation.Image(
                            bitmap = thumb,
                            contentDescription = "Додане зображення",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Text(
                        "Зображення додано — поставте питання",
                        color = AppTheme.colors.textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f).padding(horizontal = AppDims.spaceM)
                    )
                    Text(
                        "✕",
                        color = AppTheme.colors.textMuted,
                        fontSize = 16.sp,
                        modifier = Modifier.clip(CircleShape).clickable { pendingImage = null }.padding(8.dp)
                    )
                }
            }
            val listening = micOn && query.isEmpty()
            var focused by remember { mutableStateOf(false) }
            val lit = animateFloatAsState(if (listening) 1f else if (focused) 0.6f else 0f, tween(500), label = "inputGlow")
            Row(
                Modifier.fillMaxWidth().inputGlow(c.accent) { lit.value }
                    .clip(RoundedCornerShape(26.dp)).background(c.glassBackground).border(1.dp, c.glassBorder, RoundedCornerShape(26.dp)).padding(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderIcon(Icons.Default.Image, "Додати зображення") {
                    imagePicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                    // Хвиля показує, що мікрофон справді чує; щойно з'являються слова — видно слова
                    if (listening && heard.isEmpty() && !focused) MicWaveBars(wave, Modifier.fillMaxWidth().height(26.dp))
                    BasicTextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused && !focused) muteMic(); focused = it.isFocused },
                        textStyle = TextStyle(color = c.textPrimary, fontSize = 15.sp, lineHeight = 20.sp), cursorBrush = SolidColor(c.accent), maxLines = 4,
                        visualTransformation = rememberEventHighlight(typed?.spans.orEmpty()),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                        decorationBox = { inner ->
                            if (query.isEmpty()) {
                                if (heard.isNotEmpty()) Text(heard, color = c.accent, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3)
                                else if (!listening || focused) Text("Запитайте або скажіть…", color = c.textMuted, fontSize = 15.sp)
                            }
                            inner()
                        }
                    )
                }
                val stop = busy && query.isBlank()
                RoundAction(
                    icon = when { stop -> Icons.Default.Stop; query.isNotBlank() || pendingImage != null -> Icons.Default.ArrowUpward; else -> MicIcon },
                    label = when { stop -> "Зупинити"; query.isNotBlank() || pendingImage != null -> "Надіслати"; micOn -> "Вимкнути мікрофон"; else -> "Увімкнути мікрофон" },
                    color = when { stop -> c.danger; query.isNotBlank() || pendingImage != null || micOn -> c.accent; else -> c.textPrimary.copy(alpha = 0.16f) }
                ) {
                    when {
                        stop -> stopGeneration()
                        query.isNotBlank() || pendingImage != null -> send()
                        micOn -> muteMic()
                        else -> { focus.clearFocus(); shouldListen.value = true; startListening() }
                    }
                }
            }
            Spacer(Modifier.height(AppDims.spaceM))
        }

        // Персонаж: у порожньому чаті великий по центру, у розмові — маленький у шапці
        val f by animateFloatAsState(if (empty) 0f else 1f, spring(dampingRatio = 0.78f, stiffness = 190f), label = "buddyMove")
        val density = LocalDensity.current
        val small = 42f / BIG_BUDDY.value
        OrbBuddy(
            mood = when {
                steps.isNotEmpty() || voiceState == VoiceState.THINKING -> BuddyMood.THINK
                voiceState == VoiceState.SPEAKING -> BuddyMood.SPEAK
                micOn -> BuddyMood.LISTEN
                visible.lastOrNull()?.role == "error" -> BuddyMood.ERROR
                else -> BuddyMood.IDLE
            },
            size = BIG_BUDDY, micLevel = { wave.level() },
            onTap = { if (busy) stopGeneration() else { focus.clearFocus(); shouldListen.value = true; startListening() } },
            modifier = Modifier.align(Alignment.TopStart).graphicsLayer {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                val sc = 1f + (small - 1f) * f
                scaleX = sc; scaleY = sc
                with(density) {
                    val x0 = (maxWidth.toPx() - size.width) / 2; val y0 = maxHeight.toPx() * 0.10f + headerH.toPx() / 2
                    translationX = x0 + (AppDims.spaceL.toPx() - x0) * f
                    translationY = y0 + ((headerH.toPx() - size.height * small) / 2 - y0) * f
                }
            }
        )

        if (showArchive) {
            ChatArchiveScreen(
                onOpen = { chat -> stopGeneration(); ChatHistoryManager.restore(chat.id); showArchive = false },
                onClose = { showArchive = false }
            )
        }
    }
}

private val BIG_BUDDY = 124.dp
private const val THINKING = "Думаю…"

/** Текст відповіді без службового блоку роздумів, який деякі моделі пишуть на початку. */
private fun visibleAnswer(raw: String): String {
    val t = raw.trimStart()
    if (!t.startsWith("<")) return raw
    if (t.startsWith("<think>")) return t.substringAfter("</think>", "").trimStart()
    return if ("<think>".startsWith(t)) "" else raw   // тег ще дописується
}

@Composable
private fun HeaderIcon(icon: ImageVector, label: String, onClick: () -> Unit) =
    IconButton(modifier = Modifier.size(40.dp), onClick = onClick) { Icon(icon, contentDescription = label, tint = AppTheme.colors.textSecondary, modifier = Modifier.size(21.dp)) }

@Composable
private fun RoundAction(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(color, tween(220), label = "action")
    Box(Modifier.size(42.dp).clip(CircleShape).background(bg).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        androidx.compose.animation.AnimatedContent(icon, label = "actionIcon") { Icon(it, contentDescription = label, tint = Color.White, modifier = Modifier.size(21.dp)) }
    }
}

private val MicIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Mic", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M12 14c1.66 0 2.99-1.34 2.99-3L15 5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72h-1.7z"
        ),
        fill = SolidColor(Color.Black)
    ).build()
}

/** Швидкий вибір моделі та індикатор стану рушія у шапці чату. */
@Composable
private fun ModelChip(vm: AppListViewModel) {
    val ready by vm.llmReady.collectAsStateWithLifecycle()
    val restarting by vm.llmRestarting.collectAsStateWithLifecycle()
    val downloaded by vm.downloadedModelIds.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    // Список завантажених моделей читаємо з диска щоразу при відкритті — не залежимо від того, чи вже оновився StateFlow
    LaunchedEffect(open) { if (open) vm.refreshDownloadedModels() }
    val models = ModelRepository.AVAILABLE_MODELS
    val current = models.find { it.id == vm.currentModelId }
    val backend = if (vm.currentModelId.startsWith("gguf-")) "llama.cpp"
        else when (settings.llmBackend) { "gpu" -> "GPU"; "cpu" -> "CPU"; else -> "Auto" }
    val dot = when {
        restarting -> AppTheme.colors.warning
        ready -> AppTheme.colors.success
        else -> AppTheme.colors.textMuted
    }
    val onDisk = vm.currentModelId in downloaded
    // Модель вантажиться при першому запиті, тому «не в пам'яті» ≠ «не завантажено»
    val state = when {
        restarting -> "завантаження…"
        ready -> backend
        onDisk -> "готова"
        downloaded.isEmpty() -> "…"
        else -> "немає на пристрої"
    }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(AppDims.radiusS))
                .background(AppTheme.colors.glassBackground)
                .border(1.dp, AppTheme.colors.glassBorder, RoundedCornerShape(AppDims.radiusS))
                .clickable { open = true }
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(AppDims.spaceS))
            Text(
                (current?.name ?: vm.currentModelId) + " · " + state,
                color = AppTheme.colors.textPrimary, fontSize = 11.sp, maxLines = 1
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = AppTheme.colors.textMuted, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val available = models.filter { it.id in downloaded }
            if (available.isEmpty()) {
                DropdownMenuItem(text = { Text("Немає завантажених моделей") }, onClick = { open = false }, enabled = false)
            }
            available.forEach { m ->
                DropdownMenuItem(
                    text = { Text(m.name + if (m.id == vm.currentModelId) "  ✓" else "") },
                    onClick = {
                        open = false
                        if (m.id != vm.currentModelId) vm.setCurrentModel(m.id)
                    }
                )
            }
        }
    }
}

/** Бульбашка повідомлення: користувач (акцент), асистент (скло), помилка (з дією). Довге натискання — копіювати/поділитись. */
@Composable
private fun MessageBubble(msg: ChatMessage, maxWidth: Dp, onAction: (String) -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val c = AppTheme.colors
    val isUser = msg.role == "user"
    val isError = msg.role == "error"
    val tag = ChatEngine.SOURCES_TAG
    val bodyText = msg.content.substringBefore(tag).trim()
    val sources = remember(msg.content) {
        if (!msg.content.contains(tag)) emptyList()
        else msg.content.substringAfter(tag).trim().lines().mapNotNull { l ->
            val parts = l.split('\t')
            if (parts.size >= 2 && parts[1].startsWith("http")) parts[0].trim() to parts[1].trim() else null
        }
    }
    val shape = if (isUser) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    val bg = when { isError -> c.danger.copy(alpha = 0.12f); isUser -> c.accent.copy(alpha = 0.20f); else -> c.glassBackground }
    val border = when { isError -> c.danger.copy(alpha = 0.5f); isUser -> c.accent.copy(alpha = 0.4f); else -> c.glassBorder }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Box {
            Column(
                modifier = Modifier
                    .widthIn(max = maxWidth)
                    .clip(shape)
                    .background(bg)
                    .border(1.dp, border, shape)
                    .pointerInput(msg) { detectTapGestures(onLongPress = { menu = true }) }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                // Погоду, курс валют і маршрут показуємо карткою; решту — текстом
                val card = remember(bodyText) { if (isUser || isError) null else com.dynamicai.launcher.ui.parseChatCard(bodyText) }
                if (card != null) com.dynamicai.launcher.ui.ChatCardView(card)
                else Text(
                    bodyText,
                    color = if (isError) c.danger else c.textPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (isUser) FontWeight.Medium else FontWeight.Normal
                )
                if (sources.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Джерела", color = c.textSecondary, fontSize = 11.sp)
                    sources.forEachIndexed { i, (title, url) ->
                        val host = try { URI(url).host.orEmpty().removePrefix("www.") } catch (_: Exception) { url }
                        Text(
                            "${i + 1}. $host" + if (title.isNotBlank() && !title.equals(host, true)) " — $title" else "",
                            color = c.accent, fontSize = 12.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clickable {
                                    try {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (_: Throwable) {}
                                }
                                .padding(vertical = 3.dp)
                        )
                    }
                }
                if (isError && msg.action != null) {
                    TextButton(onClick = { onAction(msg.action) }) {
                        Text(
                            if (msg.action == "restart") "Перезапустити рушій" else "Спробувати ще раз",
                            color = c.accent, fontSize = 13.sp
                        )
                    }
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Копіювати") }, onClick = {
                    menu = false
                    try {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("message", bodyText))
                        Toast.makeText(ctx, "Скопійовано", Toast.LENGTH_SHORT).show()
                    } catch (_: Throwable) {}
                })
                DropdownMenuItem(text = { Text("Поділитись") }, onClick = {
                    menu = false
                    try {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, bodyText)
                        }
                        ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) {}
                })
            }
        }
    }
}

private fun stateColor(voiceState: VoiceState, c: AppColors): Color = when (voiceState) {
    VoiceState.LISTENING -> c.successLight
    VoiceState.SPEAKING -> c.pink
    VoiceState.THINKING -> c.accentLight
    else -> c.accent
}

@Composable
fun AuroraBackground(voiceState: VoiceState, modifier: Modifier = Modifier) {
    // Цикл 24 с — повільний рух; ~30 к/с замість 120 на весь екран (на око те саме, RenderThread у 4 рази легший)
    val phase by androidx.compose.runtime.produceState(0f) {
        val start = androidx.compose.runtime.withFrameMillis { it }
        while (true) {
            androidx.compose.runtime.withFrameMillis { value = ((it - start) % 24000L) / 24000f }
            kotlinx.coroutines.delay(33)
        }
    }
    val stateTint by animateColorAsState(stateColor(voiceState, AppTheme.colors), tween(1200), label = "auroraTint")
    val second = AppTheme.colors.accent
    val third = AppTheme.colors.pink
    val dust = AppTheme.colors.textPrimary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val a = (2.0 * Math.PI * phase).toFloat()
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            val c = Offset(cx, cy)
            drawCircle(brush = Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center = c, radius = r), radius = r, center = c)
        }
        blob(stateTint, w * (0.5f + 0.35f * cos(a)), h * (0.35f + 0.2f * sin(2f * a)), w * 0.95f, 0.17f)
        blob(second, w * (0.5f + 0.4f * sin(a)), h * (0.72f + 0.12f * cos(a)), w * 0.8f, 0.12f)
        blob(third, w * (0.5f + 0.3f * cos(2f * a + 1f)), h * (0.5f + 0.3f * sin(a + 2f)), w * 0.7f, 0.08f)

        // Повільні частинки, що пливуть угору й мерехтять
        for (i in 0 until 32) {
            val k = 1 + i % 3
            val sx = ((i * 7919) % 1000) / 1000f
            val sy = ((i * 104729) % 1000) / 1000f
            val y = (((sy - phase * k) % 1f) + 1f) % 1f
            val x = sx + 0.02f * sin(a * k + i)
            val tw = 0.5f + 0.5f * sin(a * (2 + i % 3) + i)
            val tint = if (i % 4 == 0) stateTint else dust
            drawCircle(
                color = tint.copy(alpha = 0.06f + 0.2f * tw),
                radius = (0.8f + (i % 3) * 0.7f).dp.toPx(),
                center = Offset(x * w, y * h)
            )
        }
    }
}

/** Обрізає відповідь приблизно до maxTokens (≈1,7 символа на токен для кирилиці) по межі речення. */
fun limitAnswer(text: String, maxTokens: Int): String {
    val maxChars = (maxTokens * 2).coerceAtLeast(200)
    if (text.length <= maxChars) return text
    val cut = text.take(maxChars)
    val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?', '…', '\n'))
    return if (end > maxChars / 3) cut.substring(0, end + 1).trim() else cut.trim() + "…"
}

/** Накопичує токени й віддає готові речення (для потокового озвучення). Ігнорує службовий блок <think>. */
class SentenceSplitter(private val onSentence: (String) -> Unit) {
    private val buf = StringBuilder()
    var fedAny = false
        private set

    fun feed(token: String) {
        fedAny = true
        buf.append(token)
        // Пропускаємо «роздуми» Qwen3 (<think>…</think>)
        if (buf.startsWith("<think>")) {
            val end = buf.indexOf("</think>")
            if (end < 0) return
            buf.delete(0, end + "</think>".length)
        }
        while (true) {
            val s = buf.toString()
            // Кінець речення: .!?… + пробіл (або новий рядок), речення не коротше 15 символів; «3.14» не ріжемо
            val m = Regex("[.!?…]+\\s|\\n").find(s, minOf(14, s.length)) ?: break
            val cut = m.range.last + 1
            val sentence = s.substring(0, cut).trim()
            buf.delete(0, cut)
            if (sentence.isNotBlank()) onSentence(sentence)
        }
    }

    /** Залишок тексту після завершення генерації. */
    fun flush() {
        if (buf.startsWith("<think>")) { buf.setLength(0); return }
        val rest = buf.toString().trim()
        buf.setLength(0)
        if (rest.isNotBlank()) onSentence(rest)
    }
}

fun processQuery(
    text: String, history: String, vm: AppListViewModel, scope: CoroutineScope,
    onStateChange: (VoiceState) -> Unit, onMessage: (ChatMessage) -> Unit, stopListening: () -> Unit,
    onLive: (String) -> Unit = {}
): Job {
    onStateChange(VoiceState.THINKING)
    stopListening()
    onMessage(ChatMessage("status", "Думаю…"))
    return scope.launch {
        try {
            // Прості команди (ліхтарик, відкрити додаток, будильник…) — миттєво, без моделі
            if (vm.settings.value.fastCommands) {
                val fast = try { vm.chatEngine.tryFastRoute(text, vm.apps.value) } catch (e: Exception) { null }
                if (fast != null) {
                    onMessage(ChatMessage("assistant", fast))
                    onStateChange(VoiceState.SPEAKING)
                    vm.tts.speakWithCallback(fast) {
                        MainScope().launch {
                            delay(400)
                            onStateChange(VoiceState.LISTENING)
                        }
                    }
                    return@launch
                }
            }
            // Керування телефоном через хмарного агента (Gemini/Groq) — локальна модель не потрібна
            if (vm.chatEngine.cloudAgentEligible(text)) {
                onMessage(ChatMessage("status", "Виконую…"))
                val r = vm.chatEngine.cloudAgent(text, history)
                if (r != ChatEngine.CLOUD_FAILED) {
                    val reply = limitAnswer(r, 700)
                    onMessage(ChatMessage("assistant", reply))
                    onStateChange(VoiceState.SPEAKING)
                    vm.tts.speakWithCallback(reply) {
                        MainScope().launch {
                            delay(400)
                            onStateChange(VoiceState.LISTENING)
                        }
                    }
                    return@launch
                }
            }
            // Хмарна модель (Gemini/Groq) відповідає без локальної — тоді вона не займає пам'ять
            val cloudFirst = vm.chatEngine.cloudPreferred(text)
            suspend fun localOrFail(): Boolean {
                if (vm.ensureLlmLoaded()) return true
                if (Edition.CLOUD_ONLY) {
                    onMessage(ChatMessage("error", "Хмарна модель недоступна. Перевірте інтернет і ключ Gemini/Groq у налаштуваннях.", "retry"))
                    onStateChange(VoiceState.LISTENING)
                    return false
                }
                onMessage(ChatMessage("error", "Модель не завантажилась. Перезапустіть рушій або оберіть іншу модель зверху.", "restart"))
                onStateChange(VoiceState.SPEAKING)
                vm.tts.speakWithCallback("Модель не завантажилась.") { onStateChange(VoiceState.LISTENING) }
                return false
            }
            if (!cloudFirst && !localOrFail()) return@launch
            // Для MNN-моделей використовуємо простий чат (без агента)
            // для LiteRT (Gemma) — з агентними інструментами
            // Налаштування «Режим агента» вимкнено — теж простий чат (короткий промпт, зручно для діагностики GPU)
            val useAgent = vm.settings.value.useAgent
            val maxTokens = vm.settings.value.maxResponseTokens
            val simple = cloudFirst || vm.currentModelId.startsWith("mnn-") || !useAgent
            val job = kotlin.coroutines.coroutineContext[Job]

            // Потокове озвучення: перше речення звучить, поки модель дописує решту
            var streamed = false
            var spokenChars = 0
            val maxSpoken = (maxTokens * 2).coerceAtLeast(200)
            val streamDone = CompletableDeferred<Unit>()
            val splitter = SentenceSplitter { sentence ->
                if (job?.isActive == false) return@SentenceSplitter   // «Стоп»: нічого нового не озвучуємо
                if (spokenChars >= maxSpoken) return@SentenceSplitter
                if (!streamed) {
                    streamed = true
                    vm.tts.beginStream { streamDone.complete(Unit) }
                    onStateChange(VoiceState.SPEAKING)
                    stopListening()
                }
                spokenChars += sentence.length
                vm.tts.speakChunk(sentence)
            }

            val onStatus: (String) -> Unit = { st -> onMessage(ChatMessage("status", st)) }
            // Текст на екрані росте разом із відповіддю; оновлюємо до ~12 разів за секунду
            val acc = StringBuilder(); var shownAt = 0L
            val feed: (String) -> Unit = { token ->
                splitter.feed(token)
                acc.append(token)
                val t = System.currentTimeMillis()
                if (t - shownAt >= 80 && job?.isActive != false) { shownAt = t; val now = acc.toString(); scope.launch { if (job?.isActive != false) onLive(now) } }
            }
            var rawAnswer = if (simple) {
                vm.chatEngine.simpleAnswer(text, feed, history, onStatus)
            } else {
                vm.chatEngine.answerWithAgent(text, history)
            }
            var usedCloud = cloudFirst
            if (rawAnswer == ChatEngine.CLOUD_FAILED) {
                // Хмара недоступна (нема мережі/ліміт) — тихо переходимо на локальну модель
                usedCloud = false
                if (!localOrFail()) return@launch
                onStatus("Хмара недоступна, відповідає локальна модель…")
                rawAnswer = vm.chatEngine.simpleAnswer(text, feed, history, onStatus, allowCloud = false)
            }
            val sourcesBlock = if (usedCloud) vm.chatEngine.takeSources() else ""
            // Довга відповідь не влазить у повідомлення і довго озвучується — обрізаємо за реченням
            val answer = limitAnswer(rawAnswer, if (usedCloud) maxOf(maxTokens, 700) else maxTokens)
            stopListening() // Примусово вимикаємо мікрофон, щоб не зчитав TTS

            // Службові відповіді рушія — показуємо як помилку з кнопкою, а не озвучуємо
            val failed = answer.startsWith("Помилка") || answer == "LLM не відповіла" || answer == "LLM не активна"
            if (failed) {
                onMessage(ChatMessage("error", "Не вдалося отримати відповідь від моделі ($answer).", "retry"))
                onStateChange(VoiceState.LISTENING)
                return@launch
            }

            onMessage(ChatMessage("assistant", answer + sourcesBlock))
            if (simple && splitter.fedAny) {
                // Дозвучуємо залишок і чекаємо кінця черги озвучення
                splitter.flush()
                if (!streamed) {
                    // Токени не стрімились (напр. fallback без стріму) — озвучуємо готову відповідь одним шматком
                    onStateChange(VoiceState.SPEAKING)
                    vm.tts.speakWithCallback(answer) {
                        MainScope().launch {
                            delay(400)
                            onStateChange(VoiceState.LISTENING)
                        }
                    }
                } else {
                    vm.tts.endStream()
                    streamDone.await()
                    delay(400)
                    onStateChange(VoiceState.LISTENING)
                }
            } else {
                onStateChange(VoiceState.SPEAKING)
                vm.tts.speakWithCallback(answer) {
                    // Чекаємо 400мс, щоб динамік повністю замовк і мікрофон не зчитав відлуння
                    MainScope().launch {
                        delay(400)
                        onStateChange(VoiceState.LISTENING)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onMessage(ChatMessage("error", "Щось пішло не так: ${e.message}", "retry"))
            onStateChange(VoiceState.IDLE)
        }
    }
}

enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING }
