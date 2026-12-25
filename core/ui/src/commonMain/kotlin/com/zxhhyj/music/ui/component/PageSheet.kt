package com.zxhhyj.music.ui.component

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.platform.PlatformBackHandler
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.close
import com.zxhhyj.ui.basic.BottomSheetProperties
import com.zxhhyj.ui.basic.SheetHost
import org.jetbrains.compose.resources.stringResource

/** 只有长菜单需要限制高度。遮罩和底色始终画到窗口边缘。 */
@Composable
fun Modifier.musicSheetBounds(): Modifier {
    val safe = WindowInsets.safeDrawing
    return widthIn(max = 720.dp).fillMaxWidth().layout { measurable, constraints ->
        val maxHeight = (constraints.maxHeight - safe.getTop(this)).coerceAtLeast(constraints.minHeight)
        val sheet = measurable.measure(constraints.copy(maxHeight = maxHeight))
        layout(sheet.width, sheet.height) { sheet.place(0, 0) }
    }
}

internal class PageSheetEntry(val key: String, val dismiss: () -> Unit, val content: @Composable () -> Unit)

class PageSheetState {
    private val entries = mutableStateListOf<PageSheetEntry>()
    internal val current: PageSheetEntry? get() = entries.lastOrNull()
    val visible: Boolean get() = entries.isNotEmpty()

    fun register(key: String, onDismiss: () -> Unit, content: @Composable () -> Unit): () -> Unit {
        val entry = PageSheetEntry(key, onDismiss, content)
        entries.add(entry)
        return { entries.remove(entry) }
    }

    fun dismissTop(): Boolean {
        val entry = current ?: return false
        entry.dismiss()
        return true
    }

    fun clear() = entries.clear()
}

val LocalPageSheetState = staticCompositionLocalOf<PageSheetState?> { null }

/** 页面管理可见性，窗口负责绘制，避免导航转场和页面内边距裁剪遮罩。 */
@Composable
fun PageSheet(key: String, visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val host = LocalPageSheetState.current
    val state = host ?: remember { PageSheetState() }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestContent by rememberUpdatedState(content)
    if (visible) {
        DisposableEffect(state, key) {
            val unregister = state.register(key, { latestDismiss() }) { latestContent() }
            onDispose(unregister)
        }
    }
    if (host == null) {
        PlatformBackHandler(enabled = visible, onBack = onDismiss)
        PageSheetHost(state)
    }
}

@Composable
fun PageSheetHost(state: PageSheetState) {
    SheetHost(
        item = state.current,
        itemKey = { it.key },
        onDismissRequest = { if (state.current === it) it.dismiss() },
        closeLabel = stringResource(Res.string.close),
        properties = BottomSheetProperties(animationSpec = tween(280), skipHalfExpanded = true),
        sheetLayoutModifier = Modifier.musicSheetBounds()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) { it.content() }
}
