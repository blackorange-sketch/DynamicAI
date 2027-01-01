package com.dynamicai.launcher

import com.dynamicai.launcher.ui.MainBackground
import com.dynamicai.launcher.ui.theme.DynamicAITheme
import com.dynamicai.launcher.ui.theme.shownBackground
import com.dynamicai.launcher.ui.ThemeReveal
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat


import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.ui.platform.LocalContext
import com.dynamicai.launcher.ui.HomeScreen
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import com.dynamicai.launcher.macro.MacroTriggerService
import com.dynamicai.launcher.overlay.FloatingDockService
import com.dynamicai.launcher.ui.IconLayoutProvider

data class HubEvent(val action: String, val query: String, val id: Long)

class MainActivity : ComponentActivity() {
    private val vm: AppListViewModel by viewModels()
    /** Зростає з кожним «Додому»: відкрите меню тоді закривається. */
    private var homePress by mutableStateOf(0)
    private var hubEvent = mutableStateOf<HubEvent?>(null)

    override fun onResume() {
        super.onResume()
        try { FloatingDockService.onHome(true) } catch (_: Exception) {}
        try { vm.refreshIfStale() } catch (_: Throwable) {}
        com.dynamicai.launcher.ui.theme.PhoneTheme.refresh()
    }

    override fun onPause() {
        super.onPause()
        try { FloatingDockService.onHome(false) } catch (_: Exception) {}
    }

    private var aiQuery: String? = null

    private fun handleHubIntent(intent: Intent?) {
        val action = intent?.getStringExtra("hub_action") ?: return
        val q = intent.getStringExtra("hub_query") ?: ""
        hubEvent.value = HubEvent(action, q, System.currentTimeMillis())
    }

    private fun handleAssistIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_ASSIST ||
            action == "android.intent.action.VOICE_COMMAND") {
            // Невелика затримка щоб activity встигла стати foreground
            Handler(Looper.getMainLooper()).postDelayed({
                                    try {
                        val i = Intent(this@MainActivity, com.dynamicai.launcher.VoiceChatActivity::class.java)
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(i)
                    } catch (_: Throwable) {}
            }, 300)
        }
        
        // Читаємо запит від AI Hub
        val q = intent?.getStringExtra("ai_query")
        if (!q.isNullOrBlank()) {
            aiQuery = q
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePress++
        handleAssistIntent(intent)
        handleHubIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleAssistIntent(intent)
        handleHubIntent(intent)
        
        // Детектор клавіатури → broadcast для FloatingDockService
        window.decorView.viewTreeObserver.addOnGlobalLayoutListener {
            try {
                val rect = Rect()
                window.decorView.getWindowVisibleDisplayFrame(rect)
                val screenHeight = resources.displayMetrics.heightPixels
                val keypadHeight = screenHeight - rect.bottom
                val isOpen = keypadHeight > screenHeight * 0.15
                val intent = Intent("com.dynamicai.KEYBOARD_STATE_CHANGED")
                    .setPackage(packageName)
                    .putExtra("is_open", isOpen)
                sendBroadcast(intent)
            } catch (_: Throwable) {}
        }
        
        // Запит дозволів на читання шпалер (потрібно для Nubia/MyOS/Xiaomi)
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES), 100)
            }
        } else {
            if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 100)
            }
        }

        setContent {
            // Мікрофон потрібен голосовому вводу (утримування персонажа, голосовий чат)
            val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            val appCtx = applicationContext
            LaunchedEffect(Unit) {
                val granted = ContextCompat.checkSelfPermission(
                    appCtx, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
                // Автозапуск макросів за подіями (якщо є макроси з тригерами)
                MacroTriggerService.sync(appCtx)
            }

            val settings by vm.settings.collectAsStateWithLifecycle()
            // Динамічна прозорість: якщо є кастомне фото — непрозорий фон (щоб системні шпалери не просвічували),
            // якщо немає — прозорий (системні шпалери видно, як раніше)
            val hasCustomBg = settings.shownBackground.isNotBlank()
            val dynamicBg = if (hasCustomBg) Color(0xFF000000) else Color.Transparent
            // Єдина тема: наші кольори + Material-схема, побудована з них
            ThemeReveal(settings.appTheme, settings.accentColor) { themeId, accent ->
            DynamicAITheme(themeId = themeId, backgroundOverride = dynamicBg, accentOverride = accent) {
                Surface(color = dynamicBg, modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        MainBackground(settings)
                        IconLayoutProvider(settings) {
                            HomeScreen(vm = vm, hubEvent = hubEvent.value, homePress = homePress)
                        }
                    }
                }
            }
            }
        }
    }
}
