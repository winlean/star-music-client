package com.zxhhyj.music.ui.screen.albumcnt

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.model.UiState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.feature.browse.impl.AlbumDetailViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.detail_contributed_artists
import com.zxhhyj.music.resources.detail_stats_duration
import com.zxhhyj.music.resources.detail_stats_songs
import com.zxhhyj.music.resources.detail_stats_source
import com.zxhhyj.music.resources.unknown_album_artist
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.basic.DetailSectionTitle
import com.zxhhyj.ui.basic.DetailStats
import com.zxhhyj.music.ui.component.detailSourceLabel
import com.zxhhyj.music.ui.item.ArtistSectionRow
import com.zxhhyj.music.ui.item.DetailSongRow
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.groupedRoundColumn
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
    if (state !is UiState.Content) {
        LibraryReadStatus(state, viewModel::retryLoad)
        return
    }

    val (songs, artists) = state.data
    val sources by viewModel.sources.collectAsState()
    val cover = songs.firstOrNull()?.coverUrl
    val totalDurationMs = songs.sumOf { (it.duration ?: 0L) * 1000L }
    val sourceLabel = detailSourceLabel(songs, sources)

    AppScaffold(
        modifier = Modifier.fillMaxSize().background(StarTheme.colors.background),
        topBar = {
            AppCenterTopBar(title = { Text(text = albumName) })
        },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = insets,
        ) {
            item(key = "header") {
                AlbumHeader(
                    albumName = albumName,
                    cover = cover,
                    artists = artists.map { it.name },
                    songCount = songs.size,
                    totalDurationMs = totalDurationMs,
                    sourceLabel = sourceLabel,
                    onOpenArtist = viewModel::openArtist,
                )
            }
            groupedRoundColumn(songs, key = { song -> "${song.sourceId}-${song.data}" }) { index, song ->
                DetailSongRow(index = index, song = song) {
                    viewModel.play(index)
                }
            }
            if (artists.isNotEmpty()) {
                item {
                    DetailSectionTitle(stringResource(Res.string.detail_contributed_artists))
                }
                groupedRoundColumn(artists, key = { "artist-${it.name}" }) { _, artist ->
                    ArtistSectionRow(
                        name = artist.name,
                        coverUrl = artist.coverUrl,
                        songCount = artist.songCount,
                        onOpen = { viewModel.openArtist(artist.name) },
                        onPlay = { viewModel.playArtist(artist.name) },
                    )
                }
            }
            item {
                Spacer(Modifier.height(StarTheme.spacing.xl))
            }
        }
    }
}

@Composable
private fun AlbumHeader(
    albumName: String,
    cover: String?,
    artists: List<String>,
    songCount: Int,
    totalDurationMs: Long,
    sourceLabel: String,
    onOpenArtist: (String) -> Unit,
) {
    val colors = StarTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        AppAsyncImage(
            modifier = Modifier.size(220.dp),
            data = cover,
        )
        Spacer(Modifier.height(StarTheme.spacing.sm))
        Text(
            text = albumName,
            color = colors.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        val artistText = if (artists.isEmpty()) {
            stringResource(Res.string.unknown_album_artist)
        } else {
            artists.joinToString(" / ")
        }
        Text(
            text = artistText,
            color = if (artists.size == 1) colors.primary else colors.onSurfaceVariant,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = if (artists.size == 1) {
                Modifier.clickable { onOpenArtist(artists.first()) }
            } else {
                Modifier
            },
        )
        Spacer(Modifier.height(StarTheme.spacing.sm))
        DetailStats(
            songCount.toString() to stringResource(Res.string.detail_stats_songs),
            totalDurationMs.toTimeString() to stringResource(Res.string.detail_stats_duration),
            sourceLabel to stringResource(Res.string.detail_stats_source),
        )
    }
}
