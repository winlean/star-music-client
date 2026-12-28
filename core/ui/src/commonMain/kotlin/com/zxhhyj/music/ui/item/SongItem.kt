package com.zxhhyj.music.ui.item

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.theme.LocalContentColor
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.sae.domain.model.media.DownloadState
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.data.media.cache.playbackCacheKey
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.component.MetadataTag
import com.zxhhyj.music.ui.component.SoundQualityIcon
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.item.Item
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.ic_material_check
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.resources.source_provider_local
import com.zxhhyj.music.resources.source_provider_navidrome
import com.zxhhyj.music.resources.song_tag_cloud
import com.zxhhyj.music.resources.song_tag_other
import com.zxhhyj.music.resources.song_tag_downloaded
import com.zxhhyj.music.resources.song_tag_download_failed
import com.zxhhyj.music.resources.song_tag_downloading
import com.zxhhyj.music.resources.song_tag_not_downloaded
import com.zxhhyj.music.ui.item.LocalDownloadStates
import com.zxhhyj.music.ui.item.LocalSongActions
import com.zxhhyj.music.ui.settings.LocalUiSettings

@Composable
private fun SongItemBase(
    songBean: SongBean,
    selected: Boolean,
    selectionMode: Boolean,
    onLongClick: (() -> Unit)?,
    actions: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) StarTheme.colors.primary.copy(alpha = 0.12f) else Color.Transparent
            )
    ) {
        val remote = songBean.sourceId != null && songBean.sourceId != LOCAL_MEDIA_SOURCE_ID
        Item(
            icon = {
                AppAsyncImage(
                    modifier = Modifier.size(50.dp),
                    data = songBean.coverUrl
                )
            },
            text = {
                // 标题和歌手一律左对齐：长标题会被截断占满整行，居中会让短标题和长标题的起点对不上。
                // Titles stay left-aligned; centering makes truncated and short titles start at different x.
                Text(
                    text = songBean.songName,
                    color = StarTheme.colors.onSurface,
                    fontSize = 15.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Start,
                    overflow = TextOverflow.Ellipsis
                )
            },
            subText = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (LocalUiSettings.current.showSoundQualityLabel && songBean.bitrate != null) {
                        SoundQualityIcon(song = songBean)
                    }
                    SourceMetadataTag(songBean)
                    if (remote) DownloadMetadataTag(songBean)
                    Text(
                        text = songBean.artistName ?: stringResource(Res.string.unknown),
                        modifier = Modifier.weight(1f, fill = false),
                        color = StarTheme.colors.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 1,
                        textAlign = TextAlign.Start,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                CompositionLocalProvider(LocalContentColor provides StarTheme.colors.onSurfaceVariant) {
                    if (selectionMode) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) StarTheme.colors.primary else Color.Transparent
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) StarTheme.colors.primary else StarTheme.colors.outline,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = vectorResource(Res.drawable.ic_material_check),
                                    contentDescription = null,
                                    tint = StarTheme.colors.onPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(StarTheme.spacing.sm))
                    }
                    actions.invoke()
                }
            },
            onLongClick = onLongClick,
        ) {
            onClick.invoke()
        }
    }
}

@Composable
fun SongItem(
    songBean: SongBean,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    onClick: () -> Unit
) {
    val overlayActions = LocalSongActions.current
    SongItemBase(
        songBean = songBean,
        selected = selected,
        selectionMode = selectionMode,
        onLongClick = onLongClick,
        actions = {
            actions.invoke()
            AppIconButton(modifier = Modifier.testTag("song-menu"), onClick = { overlayActions.showSongMenu(songBean) }) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                    contentDescription = stringResource(Res.string.more)
                )
            }
        },
        onClick = onClick
    )
}

@Composable
fun SongItem(songBean: SongBean) {
    SongItem(songBean = songBean, actions = {}) {}
}

@Composable
private fun SourceMetadataTag(song: SongBean) {
    val sourceId = song.sourceId ?: LOCAL_MEDIA_SOURCE_ID
    val (label, tint) = when {
        sourceId == LOCAL_MEDIA_SOURCE_ID -> stringResource(Res.string.source_provider_local) to Color(0xFF22A06B)
        sourceId == "star-music-cloud" || sourceId.startsWith("star-music-cloud:") ->
            stringResource(Res.string.song_tag_cloud) to Color(0xFF7C5CFC)
        sourceId == "navidrome" || sourceId.startsWith("navidrome:") ->
            stringResource(Res.string.source_provider_navidrome) to Color(0xFF0F8A7E)
        else -> stringResource(Res.string.song_tag_other) to StarTheme.colors.onSurfaceVariant
    }
    MetadataTag(text = label, tint = tint)
}

@Composable
private fun DownloadMetadataTag(song: SongBean) {
    val downloads = LocalDownloadStates.current
    val state by remember(downloads, song.sourceId, song.data) {
        val key = downloadKey(song)
        derivedStateOf { downloads.value[key] ?: DownloadState.NotCached }
    }
    val (label, tint) = when (val current = state) {
        DownloadState.Cached -> stringResource(Res.string.song_tag_downloaded) to Color(0xFF22A06B)
        DownloadState.NotCached -> stringResource(Res.string.song_tag_not_downloaded) to StarTheme.colors.onSurfaceVariant
        is DownloadState.Downloading -> {
            val text = current.fraction?.let { fraction ->
                "${stringResource(Res.string.song_tag_downloading)} ${(fraction.coerceIn(0f, 1f) * 100).toInt()}%"
            } ?: stringResource(Res.string.song_tag_downloading)
            text to StarTheme.colors.primary
        }
        is DownloadState.Failed -> stringResource(Res.string.song_tag_download_failed) to StarTheme.colors.error
    }
    MetadataTag(text = label, tint = tint)
}

private fun downloadKey(song: SongBean): String =
    playbackCacheKey(sourceId = song.sourceId ?: LOCAL_MEDIA_SOURCE_ID, itemKey = song.data)
