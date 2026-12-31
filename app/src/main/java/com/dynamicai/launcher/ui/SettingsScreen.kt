package com.dynamicai.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.AppListViewModel
import com.dynamicai.launcher.data.LauncherSettings
import com.dynamicai.launcher.ui.theme.AppTheme

/** Дії, які налаштування просять виконати головний екран. */
class SettingsActions(
    val openPage: (String) -> Unit,
    val openWallpaper: () -> Unit,
    val openDockEditor: () -> Unit,
    val openFolders: () -> Unit,
    val openMacros: () -> Unit,
    val openNotes: () -> Unit,
    val toggleFloatingDock: () -> Unit,
    val requestOverlayPermission: () -> Unit,
    val testLlm: suspend (String) -> String?
)

/** Одна сторінка налаштувань: заголовок із «назад» і вміст (див. [SettingsNav]). */
@Composable
fun SettingsScreen(
    page: String,
    vm: AppListViewModel,
    settings: LauncherSettings,
    onChange: (LauncherSettings) -> Unit,
    floatingDockActive: Boolean,
    overlayPermissionGranted: Boolean,
    actions: SettingsActions,
    onBack: () -> Unit
) {
    Column(
        Modifier.fillMaxSize()
            .background(AppTheme.colors.background.copy(alpha = settings.backgroundAlphaPercent / 100f))
            .statusBarsPadding().imePadding()
    ) {
        // Заголовок не прокручується: «назад» завжди під рукою
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад", tint = AppTheme.colors.textPrimary) }
            Text(SettingsNav.title(page), color = AppTheme.colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            when (page) {
                "assistant" -> AssistantPage(settings, onChange)
                "models" -> ModelsPage(vm, settings, onChange, actions)
                "models:catalog" -> ModelCatalogPage(vm)
                "models:advanced" -> ModelAdvancedPage(vm, settings, onChange, actions)
                "look" -> LookPage(vm, settings, onChange, actions)
                "look:grid" -> GridPage(settings, onChange)
                "home" -> HomePage(vm, settings, onChange, floatingDockActive, actions)
                "home:dock" -> FloatingDockPage(settings, onChange, floatingDockActive, overlayPermissionGranted, actions)
                "tools" -> ToolsPage(settings, onChange, actions)
                "tools:battery" -> BatteryPage()
                "tools:defaults" -> DefaultAppsPage(settings, onChange)
                "tools:vacuum" -> VacuumPage(settings, onChange)
                "tools:car" -> CarPage(settings, onChange)
                "permissions" -> SettingsPermissionsSection()
                "system" -> SystemPage(vm, settings, onChange)
            }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}
