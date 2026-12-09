package com.dynamicai.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import android.util.Log

object CustomBackgroundLoader {

    private const val BG_FILE = "custom_bg.img"

    /**
     * Копіює зображення з URI у внутрішнє сховище додатку.
     * Повертає шлях з маркером версії (для примусового перезавантаження).
     */
    suspend fun saveFromUri(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val file = File(ctx.filesDir, BG_FILE)
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            Log.d("CustomBg", "saved ${file.length()} bytes to ${file.absolutePath}")
            "${file.absolutePath}?v=${System.currentTimeMillis()}"
        } catch (e: Throwable) {
            Log.e("CustomBg", "saveFromUri failed: ${e.message}", e)
            null
        }
    }

    suspend fun clear(ctx: Context) = withContext(Dispatchers.IO) {
        cachedKey = null; cachedImage = null
        try { File(ctx.filesDir, BG_FILE).delete() } catch (_: Throwable) {}
    }

    // Кеш на рівні процесу: Activity перестворюється часто, а розкодовування великого фото щоразу коштувало сотні МБ пам'яті
    @Volatile private var cachedKey: String? = null
    @Volatile private var cachedImage: ImageBitmap? = null

    suspend fun loadFromFile(filePath: String, targetWidth: Int = 720): ImageBitmap? =
        withContext(Dispatchers.IO) {
            if (filePath.isBlank()) return@withContext null
            val key = "$filePath@$targetWidth"
            if (cachedKey == key) cachedImage?.let { return@withContext it }
            try {
                val cleanPath = filePath.substringBefore("?v=")
                val file = File(cleanPath)
                if (!file.exists()) {
                    Log.w("CustomBg", "file not found: $cleanPath")
                    return@withContext null
                }
                // Спершу лише розміри, потім декодування з inSampleSize — без повнорозмірного bitmap у пам'яті
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = BitmapFactory.decodeFile(file.absolutePath, opts) ?: run {
                    Log.w("CustomBg", "decodeFile failed: $cleanPath")
                    return@withContext null
                }
                val scale = if (bitmap.width > targetWidth) targetWidth.toFloat() / bitmap.width else 1f
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).toInt(),
                        (bitmap.height * scale).toInt(),
                        true
                    ).also { if (it !== bitmap) bitmap.recycle() }
                } else bitmap
                Log.d("CustomBg", "loaded ${scaled.width}x${scaled.height} sample=$sample")
                val img = scaled.asImageBitmap()
                cachedKey = key
                cachedImage = img
                img
            } catch (e: Throwable) {
                Log.e("CustomBg", "loadFromFile failed: ${e.message}", e)
                null
            }
        }

    // ── Заздалегідь розмите фото ──
    // Раніше розмиття (Modifier.blur) рахував відеочип щокадру з окремим повноекранним буфером.
    // Тепер фото розмивається один раз на CPU у малій роздільності й просто малюється.
    @Volatile private var blurKey: String? = null
    @Volatile private var blurImage: ImageBitmap? = null

    /**
     * [blurDp] — радіус розмиття в dp (як у налаштуваннях), [screenWidthPx] і [density] — щоб розмиття
     * виглядало так само, як колишній Modifier.blur на весь екран.
     */
    suspend fun loadBlurred(filePath: String, blurDp: Int, screenWidthPx: Int, density: Float): ImageBitmap? =
        withContext(Dispatchers.Default) {
            if (filePath.isBlank()) return@withContext null
            val key = "$filePath@blur$blurDp@$screenWidthPx"
            if (blurKey == key) blurImage?.let { return@withContext it }
            // Чим сильніше розмиття, тим менша роздільність потрібна (деталей однаково не видно)
            val target = when {
                blurDp >= 40 -> 240
                blurDp >= 15 -> 360
                else -> 540
            }
            val src = loadFromFile(filePath, target) ?: return@withContext null
            try {
                val bmp = src.asAndroidBitmapCompat().copy(Bitmap.Config.ARGB_8888, true)
                val scale = bmp.width.toFloat() / screenWidthPx.coerceAtLeast(1)
                // RenderEffect: sigma ≈ 0.577·radius; три проходи box-blur із півшириною ≈ sigma дають майже гаусове розмиття
                val sigmaPx = 0.577f * blurDp * density * scale
                StackBoxBlur.blur(bmp, sigmaPx.toInt().coerceIn(1, 120))
                val img = bmp.asImageBitmap()
                // Нерозмита мала копія більше не потрібна
                if (cachedKey?.endsWith("@$target") == true) { cachedKey = null; cachedImage = null }
                blurKey = key; blurImage = img
                img
            } catch (t: Throwable) {
                Log.e("CustomBg", "blur failed: ${t.message}")
                null
            }
        }

    private fun ImageBitmap.asAndroidBitmapCompat(): Bitmap = asAndroidBitmap()
}

/** Три проходи box-blur по горизонталі й вертикалі (O(n) незалежно від радіуса). */
internal object StackBoxBlur {
    fun blur(b: Bitmap, radius: Int) {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            boxH(px, tmp, w, h, radius)
            boxV(tmp, px, w, h, radius)
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun boxH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var a = 0; var rr = 0; var g = 0; var bb = 0
            for (i in -r..r) {
                val c = src[row + i.coerceIn(0, w - 1)]
                a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; bb += c and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (bb / div)
                val out = src[row + (x - r).coerceIn(0, w - 1)]
                val inn = src[row + (x + r + 1).coerceIn(0, w - 1)]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                bb += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }

    private fun boxV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var a = 0; var rr = 0; var g = 0; var bb = 0
            for (i in -r..r) {
                val c = src[i.coerceIn(0, h - 1) * w + x]
                a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; bb += c and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (bb / div)
                val out = src[(y - r).coerceIn(0, h - 1) * w + x]
                val inn = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                a += (inn ushr 24) - (out ushr 24)
                rr += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                bb += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }
}
