package com.zxhhyj.music.ui.screen.stats

import com.zxhhyj.music.domain.stats.StatsController
import androidx.compose.runtime.LaunchedEffect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.domain.stats.DailyStats
import com.zxhhyj.music.domain.model.stats.NamedStats
import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.music.domain.stats.PlaybackStats
import com.zxhhyj.music.domain.model.stats.SongStats
import com.zxhhyj.music.domain.model.stats.StatsSummary
import com.zxhhyj.music.platform.currentDateParts
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.stats_artists
import com.zxhhyj.music.resources.stats_duration_hours_minutes
import com.zxhhyj.music.resources.stats_duration_minutes
import com.zxhhyj.music.resources.stats_empty
import com.zxhhyj.music.resources.stats_last_7_days
import com.zxhhyj.music.resources.stats_play_count
import com.zxhhyj.music.resources.stats_plays
import com.zxhhyj.music.resources.stats_recent
import com.zxhhyj.music.resources.stats_songs
import com.zxhhyj.music.resources.stats_title
import com.zxhhyj.music.resources.stats_today
import com.zxhhyj.music.resources.stats_top_albums
import com.zxhhyj.music.resources.stats_top_artists
import com.zxhhyj.music.resources.stats_top_songs
import com.zxhhyj.music.resources.stats_total
import com.zxhhyj.music.resources.stats_week
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.groupedRoundColumn
import org.jetbrains.compose.resources.stringResource

/**
 * 播放统计页：总览、最近 7 天、最近播放、最常播放的歌曲/歌手/专辑。
 * Playback statistics: summary, last 7 days, recent plays and the most played songs, artists and albums.
 */
@Composable
fun StatsScreen() {
    LaunchedEffect(Unit) { StatsController.ensureLoaded() }
    val records = StatsController.records
    val today = currentDateParts()
    val summary = remember(records, today) { PlaybackStats.summary(records, today) }
    val daily = remember(records, today) { PlaybackStats.daily(records, today, 7) }
    val topSongs = remember(records) { PlaybackStats.topSongs(records, 10) }
    val topArtists = remember(records) { PlaybackStats.topArtists(records, 10) }
    val topAlbums = remember(records) { PlaybackStats.topAlbums(records, 10) }
    val recent = remember(records) { PlaybackStats.recent(records, 12) }

    AppScaffold(
        modifier = Modifier.fillMaxSize().background(StarTheme.colors.background),
        topBar = { AppCenterTopBar(title = { Text(stringResource(Res.string.stats_title)) }) },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(), contentPadding = insets) {
            if (records.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(Res.string.stats_empty),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = adaptiveContentHorizontalPadding,
                                vertical = StarTheme.spacing.xl * 2,
                            ),
                        color = StarTheme.colors.onSurfaceVariant,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                item(key = "overview") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                    ) {
                        SummaryCard(summary)
                        DailyChartCard(daily)
                    }
                }

                item(key = "recent-header") { StatsSectionTitle(stringResource(Res.string.stats_recent)) }
                groupedRoundColumn(
                    recent,
                    key = { "${it.songKey}-${it.year}-${it.month}-${it.day}-${it.listenedMs}" },
                ) { _, record ->
                    RecentRow(record)
                }

                item(key = "top-songs-header") { StatsSectionTitle(stringResource(Res.string.stats_top_songs)) }
                groupedRoundColumn(topSongs, key = { it.songKey }) { index, song ->
                    TopSongRow(rank = index + 1, stats = song)
                }

                item(key = "top-artists-header") { StatsSectionTitle(stringResource(Res.string.stats_top_artists)) }
                groupedRoundColumn(topArtists, key = { it.name }) { index, artist ->
                    NamedRow(rank = index + 1, stats = artist)
                }

                item(key = "top-albums-header") { StatsSectionTitle(stringResource(Res.string.stats_top_albums)) }
                groupedRoundColumn(topAlbums, key = { it.name }) { index, album ->
                    NamedRow(rank = index + 1, stats = album)
                }

                item { Spacer(Modifier.height(StarTheme.spacing.xl)) }
            }
        }
    }
}

@Composable
private fun SummaryCard(summary: StatsSummary) {
    RoundColumn {
        Column(modifier = Modifier.padding(StarTheme.spacing.md)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryCell(
                    modifier = Modifier.weight(1f),
                    value = listenedText(summary.todayListenedMs),
                    label = stringResource(Res.string.stats_today),
                )
                SummaryCell(
                    modifier = Modifier.weight(1f),
                    value = listenedText(summary.weekListenedMs),
                    label = stringResource(Res.string.stats_week),
                )
                SummaryCell(
                    modifier = Modifier.weight(1f),
                    value = listenedText(summary.totalListenedMs),
                    label = stringResource(Res.string.stats_total),
                )
            }
            Spacer(Modifier.height(StarTheme.spacing.md))
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryCell(
                    modifier = Modifier.weight(1f),
                    value = summary.totalPlays.toString(),
                    label = stringResource(Res.string.stats_plays),
                    emphasize = false,
                )
                SummaryCell(
                    modifier = Modifier.weight(1f),
                    value = summary.uniqueSongs.toString(),
                    label = stringResource(Res.string.stats_songs),
                    emphasize = false,
                )
                SummaryCell(
                    modifier = Modifier.weight(1f),
                    value = summary.uniqueArtists.toString(),
                    label = stringResource(Res.string.stats_artists),
                    emphasize = false,
                )
            }
        }
    }
}

@Composable
private fun SummaryCell(
    modifier: Modifier = Modifier,
    value: String,
    label: String,
    emphasize: Boolean = true,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            color = StarTheme.colors.onSurface,
            fontSize = if (emphasize) 18.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            color = StarTheme.colors.onSurfaceVariant,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun DailyChartCard(daily: List<DailyStats>) {
    val colors = StarTheme.colors
    RoundColumn {
        Column(modifier = Modifier.padding(StarTheme.spacing.md)) {
            Text(
                text = stringResource(Res.string.stats_last_7_days),
                color = colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(StarTheme.spacing.md))
            val maxListened = daily.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1L) ?: 1L
            Row(
                modifier = Modifier.fillMaxWidth().height(120.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
            ) {
                daily.forEach { day ->
                    val fraction = (day.listenedMs.toFloat() / maxListened).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height((fraction * 112f).dp.coerceAtLeast(2.dp))
                                .clip(RoundedRectangle(4.dp))
                                .background(
                                    if (day.listenedMs > 0) colors.primary
                                    else colors.outline.copy(alpha = 0.4f)
                                )
                        )
                    }
                }
            }
            Spacer(Modifier.height(StarTheme.spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
            ) {
                daily.forEach { day ->
                    Text(
                        text = "${day.date.month}/${day.date.day}",
                        modifier = Modifier.weight(1f),
                        color = colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = adaptiveContentHorizontalPadding,
                vertical = StarTheme.spacing.sm,
            ),
        color = StarTheme.colors.primary,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun RecentRow(record: PlaybackRecord) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(StarTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        AppAsyncImage(modifier = Modifier.size(44.dp), data = record.coverUrl)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = record.songName,
                color = StarTheme.colors.onSurface,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = record.artistName ?: stringResource(Res.string.unknown),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "${record.month}/${record.day}",
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
            Text(
                text = listenedText(record.listenedMs),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun TopSongRow(rank: Int, stats: SongStats) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(StarTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        Text(
            text = rank.toString(),
            modifier = Modifier.width(20.dp),
            color = StarTheme.colors.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        AppAsyncImage(modifier = Modifier.size(44.dp), data = stats.coverUrl)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stats.songName,
                color = StarTheme.colors.onSurface,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stats.artistName ?: stringResource(Res.string.unknown),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(Res.string.stats_play_count, stats.plays),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
            )
            Text(
                text = listenedText(stats.listenedMs),
                color = StarTheme.colors.onSurfaceVariant,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun NamedRow(rank: Int, stats: NamedStats) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(StarTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        Text(
            text = rank.toString(),
            modifier = Modifier.width(20.dp),
            color = StarTheme.colors.onSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        AppAsyncImage(modifier = Modifier.size(44.dp), data = stats.coverUrl)
        Text(
            text = stats.name,
            modifier = Modifier.weight(1f),
            color = StarTheme.colors.onSurface,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(Res.string.stats_play_count, stats.plays),
            color = StarTheme.colors.onSurfaceVariant,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun listenedText(ms: Long): String {
    val totalMinutes = (ms / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        stringResource(Res.string.stats_duration_hours_minutes, hours, minutes)
    } else {
        stringResource(Res.string.stats_duration_minutes, minutes)
    }
}
