package com.dynamicai.launcher.llm

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class ModelDownloader(private val context: Context) {

    companion object {
        const val MODEL_FILE = "gemma-4-E2B-it.litertlm"
        const val MODEL_URL =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"
    }

    val modelFile: File get() = File(context.filesDir, MODEL_FILE)
    val isDownloaded: Boolean get() = modelFile.exists() && modelFile.length() > 100_000_000L

    sealed class Progress {
        data class Downloading(val percent: Int, val downloadedMb: Long, val totalMb: Long) : Progress()
        data class Complete(val file: File) : Progress()
        data class Error(val message: String) : Progress()
    }


    fun downloadUrl(url: String, fileName: String): Flow<Progress> = flow {
        println("DYN_LLM: downloadUrl START url=$url fileName=$fileName")
        Log.e("ModelDownloader", "=== downloadUrl START url=$url fileName=$fileName ===")
        // Звичайна перевірка сертифікатів: раніше її було вимкнено, і в чужій мережі файл моделі могли підмінити
        val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .readTimeout(300, TimeUnit.SECONDS)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .header("Accept-Encoding", "identity")
            .build()
        val file = File(context.filesDir, fileName)
        file.parentFile?.mkdirs() // Гарантовано створюємо папку, якщо її немає
        val tempFile = File(context.filesDir, "$fileName.tmp")

        try {
            val response = client.newCall(request).execute()
            Log.e("ModelDownloader", "Response: code=${response.code}, message=${response.message}, URL=$url")
            println("DYN_LLM: Response code=${response.code}, message=${response.message}")
            if (response.code == 404) {
                emit(Progress.Error("Модель не знайдена (404). URL недійсний."))
                return@flow
            }
            if (!response.isSuccessful) {
                emit(Progress.Error("HTTP ${response.code} - Перевірте URL"))
                return@flow
            }
            val body = response.body ?: run {
                emit(Progress.Error("Порожня відповідь"))
                return@flow
            }
            val total = body.contentLength()
            var downloaded: Long = 0
            var shownAt = 0L
            // Місця має вистачити на файл і невеликий запас, інакше телефон зависне на повному сховищі
            if (total > 0 && context.filesDir.usableSpace < total + 300_000_000L) {
                emit(Progress.Error("бракує місця, потрібно %.1f ГБ".format((total + 300_000_000L) / 1e9)))
                response.close()
                return@flow
            }

            body.byteStream().use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloaded += bytesRead
                        // Чотири оновлення за секунду замість сотень: інакше прогрес сам навантажує інтерфейс
                        val tick = System.currentTimeMillis()
                        if (tick - shownAt < 250) continue
                        shownAt = tick
                        if (total > 0) {
                            val percent = if (total > 0) ((downloaded * 100) / total).toInt() else 0
                            emit(Progress.Downloading(percent, downloaded / 1_000_000, total / 1_000_000))
                        } else {
                            // Якщо сервер не вказав розмір (наприклад, AWS), показуємо просто завантажені МБ
                            emit(Progress.Downloading(0, downloaded / 1_000_000, 0))
                        }
                    }
                }
            }
            if (total > 0 && downloaded != total) {
                tempFile.delete()
                emit(Progress.Error("Завантаження обірвалося. Спробуйте ще раз."))
                return@flow
            }
            if (file.exists()) file.delete()
            val renamed = tempFile.renameTo(file)
            if (renamed) {
                Log.e("ModelDownloader", "=== SAVED OK: ${file.absolutePath}, size=${file.length()} ===")
                emit(Progress.Complete(file))
            } else {
                Log.e("ModelDownloader", "=== RENAME FAILED: ${tempFile.absolutePath} -> ${file.absolutePath} ===")
                emit(Progress.Error("Не вдалося зберегти файл (rename failed)"))
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.e("ModelDownloader", "=== DOWNLOAD FAILED: ${t.javaClass.simpleName}: ${t.message} ===", t)
            emit(Progress.Error(when (t) {
                is javax.net.ssl.SSLException -> "захищене з'єднання не встановлено. Перевірте дату на телефоні або спробуйте іншу мережу"
                is IOException -> "немає зв'язку"
                else -> "${t.javaClass.simpleName}: ${t.message}"
            }))
        }
    }.flowOn(Dispatchers.IO)

    fun download(): Flow<Progress> = flow {
        val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        val request = Request.Builder().url(MODEL_URL).build()

        try {
            val response = client.newCall(request).execute()
            Log.d("ModelDownloader", "Response code: ${response.code}, URL: $MODEL_URL")
            if (response.code == 404) {
                emit(Progress.Error("Модель не знайдена (404). URL недійсний."))
                return@flow
            }
            if (!response.isSuccessful) {
                emit(Progress.Error("HTTP ${response.code} - Перевірте URL"))
                return@flow
            }
            val body = response.body ?: run {
                emit(Progress.Error("Порожня відповідь"))
                return@flow
            }
            val total = body.contentLength()
            val tempFile = File(context.cacheDir, "$MODEL_FILE.part")

            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = 0L
                    var lastEmit = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 250) {
                            lastEmit = now
                            val percent = if (total > 0) ((downloaded * 100) / total).toInt() else 0
                            emit(
                                Progress.Downloading(
                                    percent,
                                    downloaded / 1_048_576L,
                                    total / 1_048_576L
                                )
                            )
                        }
                    }
                }
            }

            if (modelFile.exists()) modelFile.delete()
            tempFile.renameTo(modelFile)
            emit(Progress.Complete(modelFile))
        } catch (e: IOException) {
            val detail = "${e.javaClass.simpleName}: ${e.message ?: "no message"}"
            Log.e("ModelDownloader", "=== DOWNLOAD FAILED: $detail ===", e)
            println("DYN_LLM: DOWNLOAD FAILED $detail")
            emit(Progress.Error(detail))
        }
    }.flowOn(Dispatchers.IO)
}
