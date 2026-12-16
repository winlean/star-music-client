package com.zxhhyj.music.ui.item

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_format_list_bulleted
import com.zxhhyj.music.resources.ic_material_play_arrow
import com.zxhhyj.music.resources.song_count_short
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.item.Item
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.vectorResource

/** 详情页的艺术家行：圆形头像、名字、歌曲数，右侧可播放或进入歌手页。 / Artist row on detail pages. */
@Composable
fun ArtistSectionRow(
    name: String,
    coverUrl: String?,
    songCount: Int,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    Item(
        icon = {
            AppAsyncImage(
                modifier = Modifier.size(48.dp).clip(CircleShape),
                data = coverUrl,
            )
        },
        text = {
            Text(
                text = name,
                color = StarTheme.colors.onSurface,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subText = {
            Text(
                text = pluralStringResource(Res.plurals.song_count_short, songCount, songCount),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
            )
        },
        actions = {
            AppIconButton(onClick = onPlay) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_play_arrow),
                    contentDescription = null,
                    tint = StarTheme.colors.onSurfaceVariant,
                )
            }
            AppIconButton(onClick = onOpen) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_format_list_bulleted),
                    contentDescription = null,
                    tint = StarTheme.colors.onSurfaceVariant,
                )
            }
        },
        onClick = onOpen,
    )
}

/** 详情页的专辑行：圆角封面、专辑名、歌曲数，右侧可播放或进入专辑页。 / Album row on detail pages. */
@Composable
fun AlbumSectionRow(
    albumName: String,
    coverUrl: String?,
    songCount: Int,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    Item(
        icon = {
            AppAsyncImage(
                modifier = Modifier.size(48.dp),
                data = coverUrl,
            )
        },
        text = {
            Text(
                text = albumName,
                color = StarTheme.colors.onSurface,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subText = {
            Text(
                text = pluralStringResource(Res.plurals.song_count_short, songCount, songCount),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
            )
        },
        actions = {
            AppIconButton(onClick = onPlay) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_play_arrow),
                    contentDescription = null,
                    tint = StarTheme.colors.onSurfaceVariant,
                )
            }
            AppIconButton(onClick = onOpen) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_format_list_bulleted),
                    contentDescription = null,
                    tint = StarTheme.colors.onSurfaceVariant,
                )
            }
        },
        onClick = onOpen,
    )
}
