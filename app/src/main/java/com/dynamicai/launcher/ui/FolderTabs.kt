package com.dynamicai.launcher.ui

import com.dynamicai.launcher.ui.theme.AppTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynamicai.launcher.folder.Folder
import com.dynamicai.launcher.model.AppInfo
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

@Composable
fun FolderTabs(
    folders: List<Folder>,
    apps: List<AppInfo>,
    selectedFolderId: String?,
    onSelectFolder: (Folder) -> Unit,
    onLongPressFolder: (Folder) -> Unit,
    onLaunchApp: (AppInfo) -> Unit,
    onLongPressApp: (AppInfo) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (folders.isEmpty()) return

    val selectedFolder = folders.firstOrNull { it.id == selectedFolderId }
    val folderApps: List<AppInfo> = remember(selectedFolder, apps) {
        if (selectedFolder == null) emptyList()
        else apps.filter { it.packageName in selectedFolder.packageNames }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = selectedFolder != null,
            enter = expandVertically(
                animationSpec = tween(animMs(300), easing = Motion.Decel),
                expandFrom = Alignment.Bottom
            ) + fadeIn(tween(animMs(220), delayMillis = animMs(40))),
            exit = shrinkVertically(
                animationSpec = tween(animMs(200), easing = Motion.Accel),
                shrinkTowards = Alignment.Bottom
            ) + fadeOut(tween(animMs(120)))
        ) {
            val cols = gridCells()
            LazyVerticalGrid(
                columns = cols,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppTheme.colors.glassBackgroundAlt)
                    .border(
                        width = 0.5.dp,
                        color = AppTheme.colors.textPrimary.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(vertical = 6.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = gridGapH(),
                verticalArrangement = gridGapV()
            ) {
                gridItems(folderApps, key = { it.packageName }) { app ->
                    // Та сама плитка, що у шторці: однакові підкладка, шрифт і відступи
                    AppGridItem(app, onLongClick = { onLongPressApp(app) }, onTap = { onLaunchApp(app) })
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Активна вкладка підсвічується «пігулкою», що перетікає між вкладками:
        // передній край мчить швидше, задній наздоганяє — пігулка розтягується в русі (як у Halo/Glassbar)
        val bounds = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
        val target = selectedFolderId?.let { bounds[it] }
        val left = remember { Animatable(0f) }
        val right = remember { Animatable(0f) }
        val shown = remember { Animatable(0f) }
        LaunchedEffect(target) {
            if (target == null) { shown.animateTo(0f, tween(160)); return@LaunchedEffect }
            if (shown.value < 0.01f) {
                left.snapTo(target.first); right.snapTo(target.second)
                shown.animateTo(1f, tween(180))
                return@LaunchedEffect
            }
            val toRight = target.first > left.value
            val fast = spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
            val slow = spring<Float>(dampingRatio = 0.8f, stiffness = 260f)
            launch { left.animateTo(target.first, if (toRight) slow else fast) }
            launch { right.animateTo(target.second, if (toRight) fast else slow) }
        }
        val accent = AppTheme.colors.accent
        val accentDark = AppTheme.colors.accentDark
        val density = LocalDensity.current
        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val a = shown.value
                        if (a > 0.01f) {
                            val r = CornerRadius(size.height / 2f)
                            val l = left.value; val w = (right.value - left.value).coerceAtLeast(0f)
                            drawRoundRect(
                                Brush.verticalGradient(listOf(accent.copy(alpha = 0.6f * a), accentDark.copy(alpha = 0.3f * a))),
                                topLeft = Offset(l, 0f), size = Size(w, size.height), cornerRadius = r
                            )
                            drawRoundRect(
                                accent.copy(alpha = 0.7f * a), topLeft = Offset(l, 0f), size = Size(w, size.height),
                                cornerRadius = r, style = Stroke(with(density) { 1.dp.toPx() })
                            )
                        }
                    }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                folders.forEach { folder ->
                    FolderTab(
                        label = folder.name,
                        selected = folder.id == selectedFolderId,
                        highlighted = shown.value > 0.5f || shown.targetValue > 0.5f,
                        onTap = { onSelectFolder(folder) },
                        onLongPress = { onLongPressFolder(folder) },
                        modifier = Modifier.onPlaced { c ->
                            val x = c.positionInParent().x
                            bounds[folder.id] = x to (x + c.size.width)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderTab(
    label: String,
    selected: Boolean,
    highlighted: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textColor by animateColorAsState(
        if (selected) AppTheme.colors.textPrimary else AppTheme.colors.textSecondary, tween(220), label = "tabText"
    )
    // Вибрана вкладка прозора — під нею їде спільна пігулка
    val glass = !(selected && highlighted)
    Text(
        text = label,
        color = textColor,
        fontSize = 14.sp,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(
                brush = Brush.verticalGradient(
                    if (!glass) listOf(Color.Transparent, Color.Transparent)
                    else if (selected) listOf(
                        AppTheme.colors.accent.copy(alpha = 0.6f),
                        AppTheme.colors.accentDark.copy(alpha = 0.3f)
                    ) else listOf(
                        AppTheme.colors.glassBackground,
                        AppTheme.colors.glassBackgroundAlt
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    if (!glass) listOf(Color.Transparent, Color.Transparent)
                    else if (selected) listOf(
                        AppTheme.colors.accent.copy(alpha = 0.7f),
                        AppTheme.colors.accent.copy(alpha = 0.2f)
                    ) else listOf(
                        AppTheme.colors.glassBorder,
                        AppTheme.colors.textPrimary.copy(alpha = 0.05f)
                    )
                ),
                shape = RoundedCornerShape(20.dp)
            )
            .pointerInput(label) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() }
                )
            }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
