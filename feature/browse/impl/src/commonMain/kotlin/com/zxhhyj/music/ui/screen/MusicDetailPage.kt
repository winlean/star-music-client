package com.zxhhyj.music.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.detail_stats_duration
import com.zxhhyj.music.resources.detail_stats_songs
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.ui.item.DetailSongRow
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.ui.basic.DetailSectionTitle
import com.zxhhyj.ui.basic.DetailStats
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.groupedRoundColumn
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun <T> MusicDetailPage(
    title: String,
    insets: PaddingValues,
    songs: List<SongBean>,
    artwork: Modifier,
    statistic: Pair<String, String>,
    onPlay: (Int) -> Unit,
    relatedTitle: String,
    related: List<T>,
    relatedKey: (T) -> String,
    subtitle: (@Composable () -> Unit)? = null,
    relatedRow: @Composable (T) -> Unit,
) {
    val duration = remember(songs) { songs.sumOf { (it.duration ?: 0L) * 1000L } }
    MusicLazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = insets) {
        item(key = "header") {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = adaptiveContentHorizontalPadding, vertical = StarTheme.spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
            ) {
                AppAsyncImage(modifier = artwork, data = songs.firstOrNull()?.coverUrl)
                Spacer(Modifier.height(StarTheme.spacing.sm))
                Text(
                    text = title,
                    color = StarTheme.colors.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                subtitle?.invoke()
                Spacer(Modifier.height(StarTheme.spacing.sm))
                DetailStats(
                    songs.size.toString() to stringResource(Res.string.detail_stats_songs),
                    duration.toTimeString() to stringResource(Res.string.detail_stats_duration),
                    statistic,
                )
            }
        }
        groupedRoundColumn(songs, key = { "song:" + it.sourceId + "\u0000" + it.data }) { index, song ->
            DetailSongRow(index = index, song = song) { onPlay(index) }
        }
        if (related.isNotEmpty()) {
            item(key = "related") { DetailSectionTitle(relatedTitle) }
            groupedRoundColumn(related, key = { relatedKey(it) }) { _, entry -> relatedRow(entry) }
        }
        item { Spacer(Modifier.height(StarTheme.spacing.xl)) }
    }
}
