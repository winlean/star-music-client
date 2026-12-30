package com.zxhhyj.music.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.music.domain.library.DeviceDownload
import com.zxhhyj.music.domain.library.DeviceDownloads
import com.zxhhyj.music.domain.library.DownloadErrorCode
import com.zxhhyj.music.domain.library.TrackDownloadResult
import com.zxhhyj.music.domain.library.currentDownloadSourceId
import com.zxhhyj.music.platform.supportsDownloads
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.download_busy
import com.zxhhyj.music.resources.download_cancel
import com.zxhhyj.music.resources.download_denied
import com.zxhhyj.music.resources.download_failed
import com.zxhhyj.music.resources.download_no_space
import com.zxhhyj.music.resources.download_saved
import com.zxhhyj.music.resources.download_unsupported
import com.zxhhyj.music.resources.ic_material_cloud_download
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.item.progressLabel
import com.zxhhyj.music.ui.component.MusicToast
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun rememberDeviceDownloads(): DeviceDownloads? {
    if (!supportsDownloads) return null
    val owner = currentDownloadSourceId() ?: return null
    return key(owner) {
        val scope = rememberCoroutineScope()
        remember(scope) {
            DeviceDownloads(owner, scope, onResult = { result ->
                val message = when (result) {
                    is TrackDownloadResult.Saved -> Res.string.download_saved
                    is TrackDownloadResult.Failed -> when (result.code) {
                        DownloadErrorCode.INSUFFICIENT_SPACE -> Res.string.download_no_space
                        DownloadErrorCode.DENIED -> Res.string.download_denied
                        DownloadErrorCode.RATE_LIMITED -> Res.string.download_busy
                        else -> Res.string.download_failed
                    }
                    TrackDownloadResult.Unsupported -> Res.string.download_unsupported
                }
                if (result is TrackDownloadResult.Saved) MusicToast.success(getString(message))
                else MusicToast.failure(getString(message))
            })
        }
    }
}

@Composable
internal fun ActiveDownloadRow(task: DeviceDownload.Active, onCancel: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(
            start = StarTheme.spacing.lg, end = StarTheme.spacing.sm,
            top = StarTheme.spacing.sm, bottom = StarTheme.spacing.sm,
        ),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(vectorResource(Res.drawable.ic_material_cloud_download), contentDescription = null, tint = StarTheme.colors.primary)
        Column(Modifier.weight(1f)) {
            Text(
                task.song.songName.ifBlank { stringResource(Res.string.unknown) },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = StarTheme.typography.body, color = StarTheme.colors.onSurface,
            )
            Text(task.progressLabel(), style = StarTheme.typography.caption, color = StarTheme.colors.primary)
        }
        TextButton(onClick = onCancel) { Text(stringResource(Res.string.download_cancel)) }
    }
}
