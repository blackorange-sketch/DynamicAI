package com.dynamicai.launcher.ui

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.graphics.drawable.toBitmap
import com.dynamicai.launcher.model.AppInfo
import com.dynamicai.launcher.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.os.Process
import androidx.compose.ui.platform.LocalDensity

/** Ярлик додатка (як «Нова вкладка» в Chrome): статичні/динамічні shortcuts через LauncherApps. */
class AppShortcut(val info: ShortcutInfo, val label: String, val icon: Drawable?)

object AppShortcuts {
    /** Працює лише коли лаунчер — домашній застосунок за замовчуванням; інакше повертає порожній список. */
    fun load(ctx: Context, pkg: String): List<AppShortcut> = try {
        val la = ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        if (!la.hasShortcutHostPermission()) emptyList()
        else {
            val q = LauncherApps.ShortcutQuery()
                .setPackage(pkg)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            (la.getShortcuts(q, Process.myUserHandle()) ?: emptyList())
                .filter { it.isEnabled }
                .sortedBy { it.rank }
                .take(4)
                .map {
                    AppShortcut(
                        it,
                        (it.shortLabel ?: it.longLabel ?: "").toString(),
                        try { la.getShortcutIconDrawable(it, ctx.resources.displayMetrics.densityDpi) } catch (_: Throwable) { null }
                    )
                }
        }
    } catch (_: Throwable) { emptyList() }

    fun start(ctx: Context, s: ShortcutInfo) {
        try {
            (ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps)
                .startShortcut(s, null, null)
        } catch (_: Throwable) {}
    }
}

private class AnchorPositionProvider(private val anchor: Offset, private val gapPx: Int) : PopupPositionProvider {
    /** Де опинилось меню — щоб анімація «виростала» саме з точки дотику. */
    var placed: IntOffset = IntOffset.Zero
    /** Точка дотику в координатах меню. */
    fun anchorLocal(): Offset = if (anchor == Offset.Unspecified) Offset.Unspecified
        else Offset(anchor.x - placed.x, anchor.y - placed.y)

    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize
    ): IntOffset {
        val ax = if (anchor == Offset.Unspecified) windowSize.width / 2 else anchor.x.toInt()
        val ay = if (anchor == Offset.Unspecified) windowSize.height / 2 else anchor.y.toInt()
        val x = (ax - popupContentSize.width / 2).coerceIn(gapPx, (windowSize.width - popupContentSize.width - gapPx).coerceAtLeast(gapPx))
        // Низ екрана → меню над іконкою, верх → під іконкою
        val above = ay > windowSize.height / 2
        val y = if (above) ay - popupContentSize.height - gapPx * 3 else ay + gapPx * 3
        return IntOffset(x, y.coerceIn(gapPx, (windowSize.height - popupContentSize.height - gapPx).coerceAtLeast(gapPx)))
            .also { placed = it }
    }
}

/** Контекстне меню іконки: біля пальця, зі списком ярликів додатка зверху й діями знизу (content). */
@Composable
fun AppMenuPopup(
    app: AppInfo,
    anchor: Offset,
    onDismiss: () -> Unit,
    actions: @Composable ColumnScope.() -> Unit
) {
    val ctx = LocalContext.current
    val shortcuts by produceState(initialValue = emptyList<AppShortcut>(), app.packageName) {
        value = withContext(Dispatchers.IO) { AppShortcuts.load(ctx, app.packageName) }
    }
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    // Дотик поза меню / «Назад» — меню стискається й гасне, а не зникає миттєво
    val (closing, dismiss) = rememberAnimatedDismiss(onDismiss)
    val provider = remember(anchor) { AnchorPositionProvider(anchor, gap) }
    val morph = rememberMenuMorph(closing)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = dismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            Modifier
                .morphFromPoint(morph, provider::anchorLocal, corner = 22.dp)
                .width(264.dp)
                .shadow(16.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(AppTheme.colors.surface)
                .border(0.5.dp, AppTheme.colors.glassBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
          // Вміст проявляється, коли «крапля» меню вже майже розкрилась
          Column(Modifier.fillMaxWidth().morphContent(morph)) {
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                app.bitmap?.let {
                    Image(it.asImageBitmap(), null, Modifier.size(28.dp).iconShape())
                    Spacer(Modifier.width(10.dp))
                }
                Text(app.label, color = AppTheme.colors.textPrimary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (shortcuts.isNotEmpty()) {
                shortcuts.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { AppShortcuts.start(ctx, s.info); onDismiss() }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val bmp = remember(s.info.id) { try { s.icon?.toBitmap(64, 64)?.asImageBitmap() } catch (_: Throwable) { null } }
                        if (bmp != null) Image(bmp, null, Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
                        else Spacer(Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(s.label, color = AppTheme.colors.textPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(0.5.dp).background(AppTheme.colors.glassBorder))
            }
            actions()
          }
        }
    }
}


class MenuTile(val icon: String, val label: String, val action: () -> Unit)
class MenuItemSpec(val label: String, val action: () -> Unit)

/** Меню довгого натискання на порожньому місці: плитки швидких розділів + текстові дії. */
@Composable
fun LauncherMenuPopup(
    anchor: Offset,
    onDismiss: () -> Unit,
    tiles: List<MenuTile>,
    items: List<MenuItemSpec>
) {
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val (closing, dismiss) = rememberAnimatedDismiss(onDismiss)
    val provider = remember(anchor) { AnchorPositionProvider(anchor, gap) }
    val morph = rememberMenuMorph(closing)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = dismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            Modifier
                .morphFromPoint(morph, provider::anchorLocal, startSize = 36.dp, corner = 26.dp)
                .width(300.dp)
                .shadow(18.dp, RoundedCornerShape(26.dp))
                .clip(RoundedCornerShape(26.dp))
                .background(AppTheme.colors.surface)
                .border(0.5.dp, AppTheme.colors.glassBorder, RoundedCornerShape(26.dp))
                .padding(14.dp)
        ) {
          Column(Modifier.fillMaxWidth().morphContent(morph)) {
            tiles.chunked(3).forEachIndexed { r, row ->
                Row(
                    Modifier.fillMaxWidth().padding(top = if (r == 0) 0.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { t ->
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(AppTheme.colors.textPrimary.copy(alpha = 0.07f))
                                .pressable(scaleDown = 0.93f, haptic = true) { onDismiss(); t.action() }
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(t.icon, fontSize = 22.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(t.label, color = AppTheme.colors.textPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (items.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(0.5.dp).background(AppTheme.colors.glassBorder))
                items.forEach { it0 ->
                    Text(
                        it0.label,
                        color = AppTheme.colors.textPrimary,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onDismiss(); it0.action() }
                            .padding(horizontal = 6.dp, vertical = 11.dp)
                    )
                }
            }
          }
        }
    }
}
