package com.dynamicai.launcher.llm

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.ActivationDataType
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import android.app.ActivityManager
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.data.SettingsStorage

class LiteRtLlmEngine(private val context: Context) : LlmEngine {

    companion object {
        private const val TAG = "LiteRtLlmEngine"

        /** Видаляє кеші GPU (папки litert_* у cacheDir). Повертає кількість видалених папок. */
        fun clearGpuCache(context: Context): Int {
            var n = 0
            context.cacheDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("litert_") && f.deleteRecursively()) n++
            }
            Log.e("LITERT_CFG", "clearGpuCache: removed $n dirs")
            return n
        }
    }

    private var engine: Engine? = null
    private var _isReady = false
    @Volatile var lastUsedAt: Long = 0L
        private set

    override val isReady: Boolean get() = _isReady

    @Volatile var lastError: String = ""

    private var currentSettings: LauncherSettings =
        LauncherSettings()

    /** Параметри GPU з налаштувань додатка (Налаштування → Локальна LLM → LiteRT GPU). */
    private data class LiteRtOverrides(
        val activation: String? = null,   // "FLOAT32" | "FLOAT16" | null = за замовчуванням бібліотеки
        val mtp: Boolean? = null,         // null = за замовчуванням
        val separateCache: Boolean = false
    )

    private fun readOverrides(): LiteRtOverrides {
        val st = currentSettings
        return LiteRtOverrides(
            activation = when (st.litertActivation) {
                "float32" -> "FLOAT32"
                "float16" -> "FLOAT16"
                else -> null
            },
            mtp = when (st.litertMtp) {
                "on" -> true
                "off" -> false
                else -> null
            },
            separateCache = st.litertSeparateCache
        )
    }

    /** LiteRT-LM 0.19: спекулятивне декодування (MTP) задається в EngineConfig замість глобального прапорця. */
    private fun speculativeConfig(enabled: Boolean?): com.google.ai.edge.litertlm.SpeculativeDecodingConfig? =
        enabled?.let {
            com.google.ai.edge.litertlm.SpeculativeDecodingConfig(
                if (it) com.google.ai.edge.litertlm.SpeculativeDecodingMode.ON else com.google.ai.edge.litertlm.SpeculativeDecodingMode.OFF
            )
        }

    suspend fun initialize(modelFile: File): Boolean = withContext(Dispatchers.IO) {
        if (_isReady) return@withContext true
        if (!modelFile.exists()) {
            lastError = "Файл моделі не знайдено"
            return@withContext false
        }
// Спроби різних API
        // Завантажуємо актуальні налаштування
        currentSettings = SettingsStorage(context).load()
        Log.e(TAG, "⚙️ Backend=${currentSettings.llmBackend}, Temp=${currentSettings.llmTemperature}")

        // Звільняємо стару модель перед завантаженням нової (щоб не було OOM)
        freeOldEngineBeforeLoad(modelFile)

        val attempts = mutableListOf<Pair<String, () -> Boolean>>()

        // Спроба 1: GPU (через системний OpenCL, з дозволами в маніфесті)
        attempts.add("Backend.GPU()" to {
            val ov = readOverrides()
            val spec = speculativeConfig(ov.mtp)
            // Усі кеші LiteRT живуть у папках litert_* (їх легко очистити кнопкою в налаштуваннях)
            val cacheTag = if (ov.separateCache) {
                "litert_${modelFile.nameWithoutExtension}_${ov.activation ?: "default"}_mtp${ov.mtp ?: "default"}"
            } else {
                "litert_shared"
            }
            val cachePath = File(context.cacheDir, cacheTag).also { it.mkdirs() }.path
            Log.e("LITERT_CFG", "GPU: activation=${ov.activation ?: "default"} mtp=${ov.mtp ?: "default"} cacheDir=$cachePath model=${modelFile.name}")
            val config = when (ov.activation) {
                "FLOAT32" -> EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.GPU(),
                    activationDataType = ActivationDataType.FLOAT32,
                    cacheDir = cachePath,
                    speculativeDecodingConfig = spec
                )
                "FLOAT16" -> EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.GPU(),
                    activationDataType = ActivationDataType.FLOAT16,
                    cacheDir = cachePath,
                    speculativeDecodingConfig = spec
                )
                else -> EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.GPU(),
                    cacheDir = cachePath,
                    speculativeDecodingConfig = spec
                )
            }
            val e = Engine(config)
            e.initialize()
            engine = e
            _isReady = true
            lastUsedAt = System.currentTimeMillis()
            Log.e(TAG, "✅ GPU backend OK")
            true
        })

        // Спроба 2: CPU (fallback)
        attempts.add("Backend.CPU()" to {
            val config = EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(),
                cacheDir = context.cacheDir.path
            )
            val e = Engine(config)
            e.initialize()
            engine = e
            _isReady = true
            lastUsedAt = System.currentTimeMillis()
            true
        })

        // Фільтруємо спроби згідно з налаштуванням
        val filteredAttempts = attempts.filter { (name, _) ->
            when (currentSettings.llmBackend) {
                "npu" -> name.contains("NPU")
                "gpu" -> name.contains("GPU")
                "cpu" -> name.contains("CPU")
                else -> true  // auto — пробуємо все
            }
        }
        Log.e(TAG, "🎯 Спроби: ${filteredAttempts.map { it.first }}")

        for ((name, block) in filteredAttempts) {
            try {
                block()
                lastError = ""
                Log.d(TAG, "✅ Init OK with $name")
                return@withContext true
            } catch (t: Throwable) {
                Log.e(TAG, "$name failed: ${t.message}", t)
                lastError = "$name: ${t.message}"
            }
        }

        _isReady = false
        false
    }

    override suspend fun streamComplete(prompt: String, onToken: (String) -> Unit): String? = withContext(Dispatchers.IO) {
        lastUsedAt = System.currentTimeMillis()
        val e = engine ?: return@withContext null
        val t0 = System.currentTimeMillis()
        var firstTokenAt = 0L
        try {
            // Створюємо SamplerConfig з низькою температурою
            val samplerConfig = com.google.ai.edge.litertlm.SamplerConfig(
                seed = 0,
                temperature = currentSettings.llmTemperature.toDouble(),
                topK = 40,
                topP = 0.9
            )
            val conversationConfig = com.google.ai.edge.litertlm.ConversationConfig(
                samplerConfig = samplerConfig
            )
            
            e.createConversation(conversationConfig).use { conversation ->
                // Спробувати знайти метод sendMessageAsync через reflection
                val asyncMethod = conversation.javaClass.methods.firstOrNull {
                    it.name == "sendMessageAsync" && it.parameterTypes.size == 2
                }

                if (asyncMethod != null) {
                    // LiteRT-LM підтримує стрімінг
                    val fullText = StringBuilder()
                    // Ліміт довжини: ≈2 символи на токен. Після перевищення зупиняємо розмову (якщо API це дозволяє)
                    val maxChars = currentSettings.maxResponseTokens.coerceIn(32, 4096) * 2
                    var stopped = false
                    val callback = { text: String ->
                        if (!stopped) {
                            if (firstTokenAt == 0L) firstTokenAt = System.currentTimeMillis()
                            fullText.append(text)
                            onToken(text)
                            if (fullText.length >= maxChars) {
                                stopped = true
                                cancelConversation(conversation)
                            }
                        }
                        Unit
                    }
                    asyncMethod.invoke(conversation, prompt, callback)
                    val now = System.currentTimeMillis()
                    Log.e(TAG, "⏱ stream: firstToken=${if (firstTokenAt > 0) firstTokenAt - t0 else -1}ms total=${now - t0}ms chars=${fullText.length}")
                    // Qwen3.5 / LFM3 можуть повернути блок роздумів — у відповідь він не йде
                    return@withContext MnnLlmEngine.stripThinking(fullText.toString())
                } else {
                    // Fallback: без стрімінгу
                    val message = conversation.sendMessage(prompt)
                    val result = extractText(message) ?: message?.toString() ?: ""
                    if (result.isNotBlank()) onToken(result)
                    Log.e(TAG, "⏱ sendMessage (no stream): total=${System.currentTimeMillis() - t0}ms chars=${result.length}")
                    return@withContext MnnLlmEngine.stripThinking(result)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "streamComplete failed: ${t.message}", t)
            lastError = "stream exception: ${t.message}"
            // Fallback на звичайний complete
            return@withContext complete(prompt)
        }
    }

    /** Намагається перервати генерацію через рефлексію (назва методу залежить від версії LiteRT-LM). */
    private fun cancelConversation(conversation: Any) {
        for (name in listOf("cancelProcess", "cancel", "stop", "interrupt")) {
            try {
                conversation.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }?.let {
                    it.invoke(conversation)
                    Log.e(TAG, "✂️ Генерацію перервано через $name()")
                    return
                }
            } catch (t: Throwable) {
                Log.e(TAG, "cancel via $name failed: ${t.message}")
            }
        }
        Log.e(TAG, "✂️ Метод скасування не знайдено — відповідь буде лише обрізана")
    }

    override suspend fun complete(prompt: String): String? = withContext(Dispatchers.IO) {
        lastUsedAt = System.currentTimeMillis()
        val e = engine ?: return@withContext null
        return@withContext try {
            val samplerConfig = com.google.ai.edge.litertlm.SamplerConfig(
                seed = 0, temperature = currentSettings.llmTemperature.toDouble(), topK = 40, topP = 0.9
            )
            val conversationConfig = com.google.ai.edge.litertlm.ConversationConfig(
                samplerConfig = samplerConfig
            )
            val tc0 = System.currentTimeMillis()
            e.createConversation(conversationConfig).use { conversation ->
                // LiteRT-LM сам застосовує chat template з metadata моделі
                val message = conversation.sendMessage(prompt)
                Log.e(TAG, "⏱ complete: total=${System.currentTimeMillis() - tc0}ms")
                if (message == null) {
                    lastError = "sendMessage → null"
                    return@withContext null
                }

                // Спробувати різні способи витягнути текст
                val result = extractText(message)
                if (result.isNullOrBlank()) {
                    lastError = "message class=${message.javaClass.name}, str='${message.toString()}'"
                    return@withContext message.toString()
                }
                lastError = ""
                result
            }
        } catch (t: Throwable) {
            Log.e(TAG, "complete failed: ${t.message}", t)
            lastError = "exception: ${t.javaClass.simpleName}: ${t.message}"
            null
        }
    }

    private fun extractText(message: Any): String? {
        // Спробувати методи у різних варіантах
        val methods = listOf(
            "getText", "getContent", "text", "content", "getMessage"
        )
        for (name in methods) {
            try {
                val m = message.javaClass.getMethod(name)
                val v = m.invoke(message)
                if (v is String && v.isNotBlank()) return v
            } catch (_: Throwable) {}
        }
        // Спробувати поля
        val fields = listOf("text", "content", "message")
        for (name in fields) {
            try {
                val f = message.javaClass.getField(name)
                val v = f.get(message)
                if (v is String && v.isNotBlank()) return v
            } catch (_: Throwable) {}
        }
        return null
    }

    /**
     * Звільняє пам'ять перед завантаженням нової моделі:
     * 1. Закриває старий engine (якщо є)
     * 2. Очищає посилання
     * 3. Викликає GC
     * 4. Логує вільну RAM
     */
    private fun freeOldEngineBeforeLoad(newModelFile: File) {
        try {
            engine?.let {
                try {
                    it.close()
                    Log.e(TAG, "♻️ Старий engine закрито")
                } catch (t: Throwable) {
                    Log.w(TAG, "close() failed: ${t.message}")
                }
            }
            engine = null
            _isReady = false

            // Очищаємо .tmp/.part файли (залишки від завантажень)
            try {
                context.cacheDir.listFiles()?.forEach { f ->
                    if (f.name.endsWith(".tmp") || f.name.endsWith(".part")) {
                        f.delete()
                        Log.e(TAG, "🗑️ Видалено: ${f.name}")
                    }
                }
            } catch (_: Throwable) {}

            // GC + коротка пауза
            System.gc()
            Thread.sleep(150)

            // Логуємо РЕАЛЬНУ фізичну RAM через ActivityManager
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val availMb = memInfo.availMem / 1024 / 1024
            val totalMb = memInfo.totalMem / 1024 / 1024
            val thresholdMb = memInfo.threshold / 1024 / 1024
            val modelMb = newModelFile.length() / 1024 / 1024
            val realFreeMb = availMb - thresholdMb  // скільки реально можна використати

            Log.e(TAG, "📊 Фізична RAM: avail=${availMb}MB, total=${totalMb}MB, threshold=${thresholdMb}MB, model=${modelMb}MB")
            Log.e(TAG, "📊 Реально доступно: ${realFreeMb}MB")

            if (modelMb > realFreeMb) {
                Log.w(TAG, "⚠️ Модель (${modelMb}MB) може не влізти — доступно лише ${realFreeMb}MB")
            } else {
                Log.e(TAG, "✅ RAM достатньо: треба ${modelMb}MB, є ${realFreeMb}MB")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "freeOldEngineBeforeLoad failed: ${t.message}")
        }
    }

    fun close() {
        try {
            engine?.close()
        } catch (_: Throwable) {}
        engine = null
        _isReady = false
    }
}
