package com.zxhhyj.music.ui.item


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.ui.item.LocalSongActions
import com.zxhhyj.music.ui.settings.LocalUiSettings
import com.zxhhyj.music.resources.add_to_playlist
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.SoundQualityIcon
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.item.Item
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 详情页歌曲行：序号、标题、音质标签与歌手，附带加入歌单等操作。 * Detail-page song row: track number, title, quality badge plus artist, with add-to-playlist and
 * more actions on the right. Album and artist pages use it instead of the cover-based SongItem.
 */
@Composable
fun DetailSongRow(
    index: Int,
    song: SongBean,
    onClick: () -> Unit,
) {
    val overlayActions = LocalSongActions.current
    Item(
        icon = {
            Text(
                text = (index + 1).toString(),
                modifier = Modifier.widthIn(min = 20.dp),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = song.songName,
                color = StarTheme.colors.onSurface,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subText = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (LocalUiSettings.current.showSoundQualityLabel && song.bitrate != null) {
                    SoundQualityIcon(song = song)
                }
                Text(
                    text = song.artistName ?: stringResource(Res.string.unknown),
                    color = StarTheme.colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            AppIconButton(onClick = { overlayActions.showAddToPlayList(song) }) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_add),
                    contentDescription = stringResource(Res.string.add_to_playlist),
                    tint = StarTheme.colors.onSurfaceVariant,
                )
            }
            AppIconButton(onClick = { overlayActions.showSongMenu(song) }) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                    contentDescription = null,
                    tint = StarTheme.colors.onSurfaceVariant,
                )
            }
        },
        onClick = onClick,
    )
}
