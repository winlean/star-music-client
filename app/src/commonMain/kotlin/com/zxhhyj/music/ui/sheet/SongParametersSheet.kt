package com.zxhhyj.music.ui.sheet

import androidx.compose.runtime.Composable
import com.zxhhyj.music.platform.copyTextToClipboard
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.album
import com.zxhhyj.music.resources.bit_depth
import com.zxhhyj.music.resources.bit_rate
import com.zxhhyj.music.resources.channels
import com.zxhhyj.music.resources.date_modified
import com.zxhhyj.music.resources.encoder
import com.zxhhyj.music.resources.file_path
import com.zxhhyj.music.resources.file_size
import com.zxhhyj.music.resources.genre
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.parameters_info
import com.zxhhyj.music.resources.sample_rate
import com.zxhhyj.music.resources.singer
import com.zxhhyj.music.resources.song_duration
import com.zxhhyj.music.resources.title
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.InfoRow
import com.zxhhyj.music.ui.format.timestampToString
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.ui.util.displayFilePath
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSubTitle
import com.zxhhyj.ui.basic.item.ItemTint
import org.jetbrains.compose.resources.stringResource

@Composable
fun SongParametersSheet(
    song: SongBean,
) {
    MusicMenuList(stringResource(Res.string.parameters_info)) {
        item {
            RoundColumn {
                SongParameterItem(
                    title = stringResource(Res.string.title),
                    info = song.songName
                )
                ItemDivider()
                song.duration?.let {
                    SongParameterItem(
                        title = stringResource(Res.string.song_duration),
                        info = it.toTimeString()
                    )
                    ItemDivider()
                }
                SongParameterItem(
                    title = stringResource(Res.string.album),
                    info = song.albumName ?: stringResource(Res.string.unknown)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.singer),
                    info = song.artistName ?: stringResource(Res.string.unknown)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.bit_rate),
                    info = song.bitrate?.let { "$it kbps" } ?: stringResource(Res.string.unknown)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.sample_rate),
                    info = song.samplingRate?.let { "$it Hz" }
                        ?: stringResource(Res.string.unknown)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.bit_depth),
                    info = song.bitDepth?.toString() ?: stringResource(Res.string.unknown)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.channels),
                    info = "${song.channels}"
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.file_path),
                    info = displayFilePath(song.data)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.file_size),
                    info = "${song.size / 1024 / 1024} MB"
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.date_modified),
                    info = timestampToString(song.dateModified)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.genre),
                    info = song.genre ?: stringResource(Res.string.unknown)
                )
                ItemDivider()
                SongParameterItem(
                    title = stringResource(Res.string.encoder),
                    info = song.encoder ?: stringResource(Res.string.unknown)
                )
            }
        }
        item {
            ItemSubTitle {
                Text(text = stringResource(Res.string.lyric))
            }
        }
        item {
            RoundColumn {
                ItemTint {
                    Text(text = song.lyric ?: stringResource(Res.string.unknown))
                }
            }
        }
        item {
            ItemSpacer()
        }
    }
}

@Composable
private fun SongParameterItem(title: String, info: String) {
    InfoRow(title, info) { copyTextToClipboard(info) }
}
