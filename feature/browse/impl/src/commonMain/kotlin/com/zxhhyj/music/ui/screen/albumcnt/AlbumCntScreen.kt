package com.zxhhyj.music.ui.screen.albumcnt

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.feature.browse.impl.AlbumDetailViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.detail_contributed_artists
import com.zxhhyj.music.resources.detail_stats_source
import com.zxhhyj.music.resources.unknown_album_artist
import com.zxhhyj.music.ui.component.LibraryPage
import com.zxhhyj.music.ui.component.detailSourceLabel
import com.zxhhyj.music.ui.item.ArtistSectionRow
import com.zxhhyj.music.ui.screen.MusicDetailPage
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource

/**
 * 专辑详情页：顶栏只保留标题，大封面、歌手与统计随列表滚动。 * Album detail page: the top bar only holds the title while the large cover, artist and stats scroll with
 * the list, so the header and the song list scroll as one surface.
 */
@Composable
fun AlbumCntScreen(
    viewModel: AlbumDetailViewModel,
    albumName: String,
) {
    val state = viewModel.uiState.collectAsState().value
    LibraryPage(albumName, state, viewModel::retryLoad) { content, insets ->
        val (songs, artists) = content
        val sources by viewModel.sources.collectAsState()
        MusicDetailPage(
            title = albumName,
            insets = insets,
            songs = songs,
            artwork = Modifier.size(220.dp),
            statistic = detailSourceLabel(songs, sources) to stringResource(Res.string.detail_stats_source),
            onPlay = viewModel::play,
            relatedTitle = stringResource(Res.string.detail_contributed_artists),
            related = artists,
            relatedKey = { "artist-" + it.name },
            subtitle = {
                val artist = artists.singleOrNull()
                val label = if (artists.isEmpty()) stringResource(Res.string.unknown_album_artist)
                    else artists.joinToString(" / ") { it.name }
                Text(
                    text = label,
                    color = if (artist != null) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = if (artist == null) Modifier else Modifier.clickable { viewModel.openArtist(artist.name) },
                )
            },
        ) { artist ->
            ArtistSectionRow(
                name = artist.name,
                coverUrl = artist.coverUrl,
                songCount = artist.songCount,
                onOpen = { viewModel.openArtist(artist.name) },
                onPlay = { viewModel.playArtist(artist.name) },
            )
        }
    }
}
