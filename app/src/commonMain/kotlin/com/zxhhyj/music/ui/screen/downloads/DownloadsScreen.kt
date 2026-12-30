package com.zxhhyj.music.ui.screen.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.library.currentDownloadSourceId
import com.zxhhyj.music.domain.library.toSongBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.ExportFileResult
import com.zxhhyj.music.platform.exportDownloadedFile
import com.zxhhyj.music.platform.suggestedExportFileName
import com.zxhhyj.music.platform.supportsExternalExport
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.downloads_empty
import com.zxhhyj.music.resources.downloads_title
import com.zxhhyj.music.resources.export_failed
import com.zxhhyj.music.resources.export_saved
import com.zxhhyj.music.resources.export_to_external
import com.zxhhyj.music.resources.export_unsupported
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_export
import com.zxhhyj.music.resources.ic_material_save
import com.zxhhyj.music.resources.local_copy_remove_failed
import com.zxhhyj.music.resources.local_copy_removed
import com.zxhhyj.music.resources.remove_local_copy
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.EmptyContent
import com.zxhhyj.music.ui.component.MusicListPage
import com.zxhhyj.music.ui.feature.ActiveDownloadRow
import com.zxhhyj.music.ui.item.LocalDeviceDownloads
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.music.ui.component.MusicToast
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.roundColumn
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 主动下载管理：云端歌曲删除后仍可在此查找、播放、导出或移除本地副本。 */
@Composable
fun DownloadsScreen() {
    val identity = currentDownloadSourceId()
    val downloads = LocalDeviceDownloads.current
    val active = downloads?.running.orEmpty()
    val activeKeys = active.mapTo(mutableSetOf()) { it.song.storageKey() }
    val tracks = DownloadedTrackRegistry.visibleTo(identity).filterNot { it.cacheKey in activeKeys }
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    MusicListPage(
        title = stringResource(Res.string.downloads_title),
        empty = if (tracks.isEmpty() && active.isEmpty()) {
            { EmptyContent(title = stringResource(Res.string.downloads_empty), icon = Res.drawable.ic_material_save) }
        } else null,
    ) {
        roundColumn {
            if (downloads != null) {
                items(active, key = { it.song.storageKey() }) { task ->
                    ActiveDownloadRow(task) { downloads.cancel(task.song) }
                }
            }
            items(tracks, key = { it.cacheKey }) { track ->
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_save),
                            contentDescription = null,
                        )
                    },
                    text = { Text(track.songName.ifBlank { stringResource(Res.string.unknown) }) },
                    subText = { Text(track.location) },
                    actions = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
                        ) {
                            if (supportsExternalExport) {
                                AppIconButton(
                                    enabled = !exporting,
                                    onClick = {
                                        exporting = true
                                        scope.launch {
                                            try {
                                                val fileName = suggestedExportFileName(track.songName, track.location)
                                                when (val result = exportDownloadedFile(track.location, fileName)) {
                                                    is ExportFileResult.Saved ->
                                                        MusicToast.success(getString(Res.string.export_saved, result.location))
                                                    ExportFileResult.Cancelled -> Unit
                                                    ExportFileResult.Unsupported ->
                                                        MusicToast.failure(getString(Res.string.export_unsupported))
                                                    is ExportFileResult.Failed ->
                                                        MusicToast.failure(getString(Res.string.export_failed))
                                                }
                                            } finally {
                                                exporting = false
                                            }
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.ic_material_export),
                                        contentDescription = stringResource(Res.string.export_to_external),
                                    )
                                }
                            }
                            AppIconButton(onClick = {
                                scope.launch {
                                    val removed = DownloadedTrackRegistry.removeLocalCopy(track.cacheKey)
                                    if (removed) MusicToast.success(getString(Res.string.local_copy_removed))
                                    else MusicToast.failure(getString(Res.string.local_copy_remove_failed))
                                }
                            }) {
                                Icon(
                                    imageVector = vectorResource(Res.drawable.ic_material_delete),
                                    contentDescription = stringResource(Res.string.remove_local_copy),
                                )
                            }
                        }
                    },
                    onClick = {
                        val songs = tracks.map { it.toSongBean() }
                        val index = tracks.indexOfFirst { it.cacheKey == track.cacheKey }
                        if (index >= 0) PlayerManager.play(songs, index)
                    },
                )
                ItemDivider()
            }
        }
    }
}
