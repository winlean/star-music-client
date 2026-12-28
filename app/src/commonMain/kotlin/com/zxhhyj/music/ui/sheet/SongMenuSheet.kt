package com.zxhhyj.music.ui.sheet

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.TagEditingService

import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.add_to_playlist
import com.zxhhyj.music.resources.added_to_playlist
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.hide
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_add_to_queue
import com.zxhhyj.music.resources.ic_material_cloud_download
import com.zxhhyj.music.resources.download_to_device
import com.zxhhyj.music.resources.download_saved
import com.zxhhyj.music.resources.download_failed
import com.zxhhyj.music.resources.download_no_space
import com.zxhhyj.music.resources.download_denied
import com.zxhhyj.music.resources.download_unsupported
import com.zxhhyj.music.resources.export_failed
import com.zxhhyj.music.resources.export_saved
import com.zxhhyj.music.resources.export_to_external
import com.zxhhyj.music.resources.export_unsupported
import com.zxhhyj.music.resources.ic_material_export
import com.zxhhyj.music.resources.remove_local_copy
import com.zxhhyj.music.resources.local_copy_removed
import com.zxhhyj.music.resources.local_copy_remove_failed
import com.zxhhyj.music.resources.ic_material_save
import com.zxhhyj.music.resources.ic_material_album
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.resources.ic_material_hide_source
import com.zxhhyj.music.resources.ic_material_info
import com.zxhhyj.music.resources.ic_material_person
import com.zxhhyj.music.resources.next_player
import com.zxhhyj.music.resources.parameters_info
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.resources.tag_edit_title
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.domain.library.CloudTrackDownloader
import com.zxhhyj.music.domain.library.DownloadErrorCode
import com.zxhhyj.music.domain.library.TrackDownloadResult
import com.zxhhyj.music.platform.ExportFileResult
import com.zxhhyj.music.platform.exportDownloadedFile
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.music.platform.suggestedExportFileName
import com.zxhhyj.music.platform.supportsDownloads
import com.zxhhyj.music.platform.supportsExternalExport
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun SongMenuSheet(
    mainNavigation: MainNavigator,
    songBean: SongBean,
) {
    val actions = LocalOverlayActions.current
    val coroutineScope = rememberCoroutineScope()
    val currentSong by PlayerManager.currentSong.collectAsState()
    val downloader = remember { CloudTrackDownloader(mediaHttpTransport) }
    var downloading by remember { mutableStateOf(false) }
    val isCloudSong = songBean.sourceId?.startsWith("star-music-cloud") == true
    val songKey = songBean.storageKey()
    val downloadedCopy = DownloadedTrackRegistry.find(songKey)
    MusicLazyColumn(contentModifier = Modifier.testTag("song-menu-list")) {
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                SongItem(songBean = songBean)
            }
        }
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                ItemArrowRight(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_album),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = songBean.albumName
                                ?: stringResource(Res.string.unknown)
                        )
                    },
                    subText = { Text(text = stringResource(Res.string.album)) },
                    enabled = songBean.albumName != null
                ) {
                    songBean.albumName?.let {
                        actions.dismissSheet()
                        mainNavigation.push(ScreenDestination.AlbumCnt(it))
                    }
                }
                ItemDivider()
                ItemArrowRight(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_person),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = songBean.artistName
                                ?: stringResource(Res.string.unknown)
                        )
                    },
                    subText = { Text(text = stringResource(Res.string.singer)) },
                    enabled = songBean.artistName != null
                ) {
                    songBean.artistName?.let {
                        actions.dismissSheet()
                        mainNavigation.push(ScreenDestination.SingerCnt(it))
                    }
                }
            }
        }
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                ItemArrowRight(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_add),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.add_to_playlist)) },
                    subText = { }) {
                    actions.showAddToPlayList(songBean)
                }
                ItemDivider()
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_add_to_queue),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.next_player)) },
                    subText = { },
                    enabled = currentSong != null
                ) {
                    actions.dismissSheet()
                    PlayerManager.addNextPlay(songBean)
                    // getString 需要 suspend，且只能在协程中调用（原来是 context.getString）。
                    coroutineScope.launch {
                        ComposeToast.postToast(getString(Res.string.added_to_playlist))
                    }
                }
                if (isCloudSong && supportsDownloads) {
                    ItemDivider()
                    Item(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_cloud_download),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.download_to_device)) },
                        subText = { },
                        enabled = !downloading,
                    ) {
                        downloading = true
                        coroutineScope.launch {
                            try {
                                val result = downloader.download(
                                    trackId = songBean.data,
                                    sourceId = songBean.sourceId.orEmpty(),
                                    displayName = songBean.songName,
                                    mimeType = songBean.mimeType,
                                    expectedBytes = songBean.size,
                                ) { }
                                if (result is TrackDownloadResult.Saved) {
                                    DownloadedTrackRegistry.record(
                                        cacheKey = songKey,
                                        location = result.location,
                                        size = songBean.size,
                                        songName = songBean.songName,
                                        sourceId = songBean.sourceId.orEmpty(),
                                        itemKey = songBean.data,
                                        ownerUserId = com.zxhhyj.music.data.auth.StarMusicAuthRepository.user?.sub.orEmpty(),
                                        serverUrl = com.zxhhyj.music.data.auth.StarMusicAuthRepository.sessionServerUrl.orEmpty(),
                                        mimeType = songBean.mimeType,
                                    )
                                }
                                ComposeToast.postToast(
                                    when (result) {
                                        is TrackDownloadResult.Saved ->
                                            getString(Res.string.download_saved, result.location)

                                        is TrackDownloadResult.Failed -> getString(
                                            when (result.code) {
                                                DownloadErrorCode.INSUFFICIENT_SPACE -> Res.string.download_no_space
                                                DownloadErrorCode.DENIED -> Res.string.download_denied
                                                else -> Res.string.download_failed
                                            },
                                        )

                                        TrackDownloadResult.Unsupported -> getString(Res.string.download_unsupported)
                                    },
                                )
                            } finally {
                                downloading = false
                            }
                        }
                    }
                }
                if (downloadedCopy != null && supportsExternalExport) {
                    ItemDivider()
                    Item(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_export),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.export_to_external)) },
                        subText = { },
                        enabled = !downloading,
                    ) {
                        downloading = true
                        coroutineScope.launch {
                            try {
                                val fileName = suggestedExportFileName(songBean.songName, downloadedCopy.location)
                                when (val result = exportDownloadedFile(downloadedCopy.location, fileName)) {
                                    is ExportFileResult.Saved ->
                                        ComposeToast.postToast(getString(Res.string.export_saved, result.location))
                                    ExportFileResult.Cancelled -> Unit
                                    ExportFileResult.Unsupported ->
                                        ComposeToast.postToast(getString(Res.string.export_unsupported))
                                    is ExportFileResult.Failed ->
                                        ComposeToast.postToast(getString(Res.string.export_failed))
                                }
                            } finally {
                                downloading = false
                            }
                        }
                    }
                }
                if (downloadedCopy != null) {
                    ItemDivider()
                    Item(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_save),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.remove_local_copy)) },
                        subText = { },
                        enabled = !downloading,
                    ) {
                        downloading = true
                        coroutineScope.launch {
                            try {
                                val removed = DownloadedTrackRegistry.removeLocalCopy(songKey)
                                if (removed) {
                                    ComposeToast.postToast(getString(Res.string.local_copy_removed))
                                } else {
                                    ComposeToast.postToast(getString(Res.string.local_copy_remove_failed))
                                }
                            } finally {
                                downloading = false
                            }
                        }
                    }
                }
                ItemDivider()
                ItemArrowRight(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_info),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(Res.string.parameters_info)
                        )
                    },
                    subText = { }) {
                    actions.showSongParameters(songBean)
                }
            }
        }
        item {
            ItemSpacer()
        }
        if (TagEditingService.canEdit(songBean)) {
            item {
                RoundColumn {
                    Item(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_edit),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.tag_edit_title)) },
                        subText = { }
                    ) {
                        actions.dismissSheet()
                        mainNavigation.push(ScreenDestination.SongTagEdit(songBean))
                    }
                }
            }
            item {
                ItemSpacer()
            }
        }
        item {
            RoundColumn {
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_hide_source),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(Res.string.hide)
                        )
                    },
                    subText = { }
                ) {
                    actions.dismissSheet()
                    MediaLibraryController.hideSong(songBean)
                }
                ItemDivider()
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_delete),
                            contentDescription = null
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(Res.string.delete)
                        )
                    },
                    subText = { }
                ) {
                    actions.showDeleteSong(songBean)
                }
            }
        }
    }
}
