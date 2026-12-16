package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.refresh_local_media_lib
import com.zxhhyj.music.resources.local_refresh_failed
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.music.ui.screen.medialib.scanFailureText
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.YesNoDialog
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun RefreshLocalMediaLibDialog() {
    val actions = LocalOverlayActions.current
    val refreshEntryId = remember { actions.dialogEntryId }
    fun dismissOwnEntry() {
        actions.dismissDialog(refreshEntryId)
    }
    YesNoDialog(
        onDismissRequest = { dismissOwnEntry() },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = stringResource(Res.string.refresh_local_media_lib),
        positive = {},
        negative = {},
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                strokeWidth = 4.dp,
                color = StarTheme.colors.primary,
            )
        }
    }
    LaunchedEffect(refreshEntryId) {
        try {
            // 刷新本地索引不应中断其它来源的播放，也不应在取消选文件时清空队列。
            // Refreshing local content must not stop other sources or clear playback when file selection is cancelled.
            val result = MediaLibraryController.scan(LOCAL_MEDIA_SOURCE_ID)
            scanFailureText(result)?.let { failure ->
                ComposeToast.postToast(getString(Res.string.local_refresh_failed, failure))
            }
        } finally {
            // 仅关闭本次扫描的条目，避免晚到的完成回调误关后来打开的对话框。
            // Dismiss only this scan entry so a late completion cannot close a newer dialog.
            dismissOwnEntry()
        }
    }
}
