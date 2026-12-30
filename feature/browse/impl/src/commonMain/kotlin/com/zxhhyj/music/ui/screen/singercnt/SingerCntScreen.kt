package com.zxhhyj.music.ui.screen.singercnt

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.feature.browse.impl.ArtistDetailViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.detail_contributed_albums
import com.zxhhyj.music.resources.detail_stats_albums
import com.zxhhyj.music.ui.component.LibraryPage
import com.zxhhyj.music.ui.item.AlbumSectionRow
import com.zxhhyj.music.ui.screen.MusicDetailPage
import org.jetbrains.compose.resources.stringResource

/**
 * 歌手详情页：顶栏只保留名字，圆形头像与统计随列表滚动。 * Artist detail page: the top bar only holds the name while the circular avatar and stats scroll with
 * the list.
 */
@Composable
fun SingerCntScreen(
    viewModel: ArtistDetailViewModel,
    artistName: String,
) {
    val state = viewModel.uiState.collectAsState().value
    LibraryPage(artistName, state, viewModel::retryLoad) { content, insets ->
        val (songs, albums) = content
        MusicDetailPage(
            title = artistName,
            insets = insets,
            songs = songs,
            artwork = Modifier.size(140.dp).clip(CircleShape),
            statistic = albums.size.toString() to stringResource(Res.string.detail_stats_albums),
            onPlay = viewModel::play,
            relatedTitle = stringResource(Res.string.detail_contributed_albums),
            related = albums,
            relatedKey = { "album-" + it.name },
        ) { album ->
            AlbumSectionRow(
                albumName = album.name,
                coverUrl = album.coverUrl,
                songCount = album.songCount,
                onOpen = { viewModel.openAlbum(album.name) },
                onPlay = { viewModel.playAlbum(album.name) },
            )
        }
    }
}
