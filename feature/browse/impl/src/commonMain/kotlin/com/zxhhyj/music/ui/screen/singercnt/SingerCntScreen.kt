package com.zxhhyj.music.ui.screen.singercnt

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.model.UiState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.feature.browse.impl.ArtistDetailViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.detail_contributed_albums
import com.zxhhyj.music.resources.detail_stats_albums
import com.zxhhyj.music.resources.detail_stats_duration
import com.zxhhyj.music.resources.detail_stats_songs
import com.zxhhyj.music.resources.detail_stats_source
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.basic.DetailSectionTitle
import com.zxhhyj.ui.basic.DetailStats
import com.zxhhyj.music.ui.component.detailSourceLabel
import com.zxhhyj.music.ui.item.AlbumSectionRow
import com.zxhhyj.music.ui.item.DetailSongRow
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.groupedRoundColumn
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
    if (state !is UiState.Content) {
        LibraryReadStatus(state, viewModel::retryLoad)
        return
    }

    val (songs, albums) = state.data
    val sources by viewModel.sources.collectAsState()
    val cover = songs.firstOrNull()?.coverUrl
    val totalDurationMs = songs.sumOf { (it.duration ?: 0L) * 1000L }
    val sourceLabel = detailSourceLabel(songs, sources)

    AppScaffold(
        modifier = Modifier.fillMaxSize().background(StarTheme.colors.background),
        topBar = {
            AppCenterTopBar(title = { Text(text = artistName) })
        },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = insets,
        ) {
            item(key = "header") {
                SingerHeader(
                    artistName = artistName,
                    cover = cover,
                    songCount = songs.size,
                    albumCount = albums.size,
                    totalDurationMs = totalDurationMs,
                    sourceLabel = sourceLabel,
                )
            }
            groupedRoundColumn(songs, key = { song -> "${song.sourceId}-${song.data}" }) { index, song ->
                DetailSongRow(index = index, song = song) {
                    viewModel.play(index)
                }
            }
            if (albums.isNotEmpty()) {
                item {
                    DetailSectionTitle(stringResource(Res.string.detail_contributed_albums))
                }
                groupedRoundColumn(albums, key = { "album-${it.name}" }) { _, album ->
                    AlbumSectionRow(
                        albumName = album.name,
                        coverUrl = album.coverUrl,
                        songCount = album.songCount,
                        onOpen = { viewModel.openAlbum(album.name) },
                        onPlay = { viewModel.playAlbum(album.name) },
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
private fun SingerHeader(
    artistName: String,
    cover: String?,
    songCount: Int,
    albumCount: Int,
    totalDurationMs: Long,
    sourceLabel: String,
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
            modifier = Modifier.size(140.dp).clip(CircleShape),
            data = cover,
        )
        Spacer(Modifier.height(StarTheme.spacing.sm))
        Text(
            text = artistName,
            color = colors.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(StarTheme.spacing.sm))
        DetailStats(
            songCount.toString() to stringResource(Res.string.detail_stats_songs),
            totalDurationMs.toTimeString() to stringResource(Res.string.detail_stats_duration),
            albumCount.toString() to stringResource(Res.string.detail_stats_albums),
        )
    }
}
