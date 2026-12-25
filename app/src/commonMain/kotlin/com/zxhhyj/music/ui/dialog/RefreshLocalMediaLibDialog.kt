package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.source_refresh_all
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.screen.medialib.localLibraryNameResource
import com.zxhhyj.music.ui.screen.medialib.scanFailureText
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.ScanRejection
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.ui.basic.YesNoDialog
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource

/** 全量刷新所有启用的在线与离线媒体源，并汇总失败提示。 */
internal suspend fun runRefreshAllAndReportFailures(localSourceName: String) {
    val displayNames = MediaLibraryController.sources.value.associate { it.id to it.displayName }
    val report = MediaLibraryController.scanAll(fullRescan = true)
    val failures = report.results.mapNotNull { (sourceId, result) ->
        if (result is ScanResult.Rejected && result.reason == ScanRejection.SOURCE_DISABLED) {
            return@mapNotNull null
        }
        val failure = scanFailureText(result)?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null
        val displayName = displayNames[sourceId]
            ?: MediaLibraryController.sources.value.firstOrNull { it.id == sourceId }?.displayName
        val sourceName = if (sourceId == LOCAL_MEDIA_SOURCE_ID && displayName == LocalMediaSource.displayName) {
            localSourceName
        } else {
            displayName?.ifBlank { sourceId } ?: sourceId
        }
        "$sourceName: $failure"
    }
    if (failures.isNotEmpty()) {
        ComposeToast.postToast(failures.joinToString("\n"))
    }
}

@Composable
fun RefreshLocalMediaLibDialog() {
    val actions = LocalOverlayActions.current
    val refreshEntryId = remember { actions.dialogEntryId }
    val localSourceName = stringResource(localLibraryNameResource())
    fun dismissOwnEntry() {
        actions.dismissDialog(refreshEntryId)
    }
    YesNoDialog(
        onDismissRequest = { dismissOwnEntry() },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = stringResource(Res.string.source_refresh_all),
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
            // 统一全量刷新所有启用的在线与离线媒体源，避免只刷新本地来源。
            runRefreshAllAndReportFailures(localSourceName)
        } finally {
            // 仅关闭本次扫描的条目，避免晚到的完成回调误关后来打开的对话框。
            // Dismiss only this scan entry so a late completion cannot close a newer dialog.
            dismissOwnEntry()
        }
    }
}
