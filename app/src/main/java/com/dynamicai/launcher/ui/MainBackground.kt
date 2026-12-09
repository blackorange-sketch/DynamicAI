package com.dynamicai.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dynamicai.launcher.data.LauncherSettings
import androidx.compose.ui.graphics.Color

@Composable
fun MainBackground(settings: LauncherSettings) {
    val ctx = LocalContext.current

    val blur = settings.wallpaperBlurRadius
    val dm = ctx.resources.displayMetrics
    // Стан не скидається при зміні розмиття — нове зображення просто замінює старе (без чорного кадру)
    var customBg by remember(settings.backgroundImageUri) {
        mutableStateOf<ImageBitmap?>(null)
    }
    LaunchedEffect(settings.backgroundImageUri, blur) {
        // Повзунок розмиття: перераховуємо, коли користувач зупинився
        if (customBg != null) kotlinx.coroutines.delay(150)
        customBg = when {
            settings.backgroundImageUri.isBlank() -> null
            // Розмите фото готується один раз (CPU, мала роздільність) — без розмиття відеочипом на кожен кадр
            blur > 0 -> CustomBackgroundLoader.loadBlurred(settings.backgroundImageUri, blur, dm.widthPixels, dm.density)
                ?: CustomBackgroundLoader.loadFromFile(settings.backgroundImageUri, 1080)
            else -> CustomBackgroundLoader.loadFromFile(settings.backgroundImageUri, 1080)
        }
    }

    // Жива аврора поверх шпалер (за бажанням у налаштуваннях)
    if (settings.liveAurora) {
        com.dynamicai.launcher.AuroraBackground(
            voiceState = com.dynamicai.launcher.VoiceState.IDLE,
            modifier = Modifier.fillMaxSize()
        )
    }

    // Малюємо ТІЛЬКИ якщо є кастомне фото.
    // Якщо немає — нічого не малюємо, і системні шпалери просвічують крізь прозорий Activity.
    if (customBg != null) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF000000))) {
            Image(
                bitmap = customBg!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // Мала розмита картинка розтягується з білінійною фільтрацією — на око як повна
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
