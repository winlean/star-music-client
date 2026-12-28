package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.ui.basic.Surface
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.YesNoDialog
import com.zxhhyj.ui.theme.StarOpacity
import com.zxhhyj.ui.theme.StarPalette
import com.zxhhyj.ui.theme.StarTheme

@Composable
internal fun MusicDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    title: String,
    positive: @Composable () -> Unit,
    negative: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (PlatformInfo.platformName != "web") {
        YesNoDialog(onDismissRequest, properties, title, positive, negative, content = content)
        return
    }

    // Compose Web 1.12.2 切换到独立 Dialog 的 SemanticsOwner 后，关闭时不会恢复主窗口。
    // 在原画布上显示模态层，使取消和确认后读屏都能立即回到当前页面。
    val focus = remember { FocusRequester() }
    val spacing = StarTheme.sizes.itemVerticalPadding
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize()
                .background(StarPalette.black.copy(alpha = StarOpacity.scrim))
                .pointerInput(properties.dismissOnClickOutside, onDismissRequest) {
                    detectTapGestures { if (properties.dismissOnClickOutside) onDismissRequest() }
                },
        )
        Surface(
            modifier = Modifier.safeDrawingPadding().padding(StarTheme.spacing.lg).widthIn(max = 480.dp)
                .semantics { dialog() }
                .onPreviewKeyEvent {
                    if (it.key != Key.Escape) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown && properties.dismissOnBackPress) onDismissRequest()
                    true
                }
                .focusRequester(focus)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .pointerInput(Unit) { detectTapGestures { } },
            shape = StarTheme.shapes.card,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = StarTheme.spacing.lg, vertical = spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                Text(title, color = StarTheme.colors.primary, style = StarTheme.typography.body)
                content()
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.lg, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    negative()
                    positive()
                }
            }
        }
    }
    LaunchedEffect(focus) { focus.requestFocus() }
}
