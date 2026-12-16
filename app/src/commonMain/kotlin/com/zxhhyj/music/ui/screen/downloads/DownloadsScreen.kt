package com.zxhhyj.music.ui.screen.downloads

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.library.currentDownloadSourceId
import com.zxhhyj.music.domain.library.toSongBean
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.downloads_empty
import com.zxhhyj.music.resources.downloads_title
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_save
import com.zxhhyj.music.resources.local_copy_removed
import com.zxhhyj.music.resources.local_copy_remove_failed
import com.zxhhyj.music.resources.remove_local_copy
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.roundColumn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 主动下载管理：云端歌曲删除后仍可在此查找、播放或移除本地副本。 */
@Composable
fun DownloadsScreen() {
    val identity = currentDownloadSourceId()
    val tracks = DownloadedTrackRegistry.visibleTo(identity)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.downloads_title)) })
        },
    ) { insets ->
        if (tracks.isEmpty()) {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = insets) {
                item { Text(text = stringResource(Res.string.downloads_empty)) }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = insets) {
                roundColumn {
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
                                AppIconButton(onClick = {
                                    scope.launch {
                                        val removed = DownloadedTrackRegistry.removeLocalCopy(track.cacheKey)
                                        ComposeToast.postToast(
                                            getString(
                                                if (removed) Res.string.local_copy_removed
                                                else Res.string.local_copy_remove_failed,
                                            ),
                                        )
                                    }
                                }) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.ic_material_delete),
                                        contentDescription = stringResource(Res.string.remove_local_copy),
                                    )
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
    }
}
