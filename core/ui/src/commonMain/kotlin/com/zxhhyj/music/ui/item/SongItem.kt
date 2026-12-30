package com.zxhhyj.music.ui.item

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.domain.library.DeviceDownload
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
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
import com.zxhhyj.music.resources.download_saving
import com.zxhhyj.music.resources.song_tag_downloaded
import com.zxhhyj.music.resources.song_tag_downloading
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
        Item(
            icon = {
                AppAsyncImage(
                    modifier = Modifier.size(50.dp),
                    data = songBean.coverUrl
                )
            },
            text = { SongRowTitle(songBean) },
            subText = { SongRowMetadata(songBean) },
            actions = {
                CompositionLocalProvider(LocalContentColor provides StarTheme.colors.onSurfaceVariant) {
                    if (selectionMode) {
                        SelectionMarker(selected)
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
    showMoreButton: Boolean = true,
    onClick: () -> Unit
) {
    SongItemBase(
        songBean = songBean,
        selected = selected,
        selectionMode = selectionMode,
        onLongClick = onLongClick,
        actions = {
            actions.invoke()
            if (showMoreButton) SongMoreButton(songBean)
        },
        onClick = onClick
    )
}

@Composable
fun SongItem(songBean: SongBean) {
    SongItem(songBean = songBean, actions = {}) {}
}

@Composable
private fun SongMoreButton(songBean: SongBean) {
    val overlayActions = LocalSongActions.current
    AppIconButton(onClick = { overlayActions.showSongMenu(songBean) }) {
        Icon(
            imageVector = vectorResource(Res.drawable.ic_material_more_vert),
            contentDescription = stringResource(Res.string.more)
        )
    }
}

@Composable
private fun SelectionMarker(selected: Boolean) {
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
}

@Composable
fun LargeSongItem(
    songBean: SongBean,
    selected: Boolean,
    selectionMode: Boolean,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(StarTheme.shapes.card)
            .semantics { if (selectionMode) this.selected = selected }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box {
            AppAsyncImage(Modifier.fillMaxWidth().aspectRatio(1f), data = songBean.coverUrl)
            if (selectionMode) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(StarTheme.spacing.sm)
                        .background(StarTheme.colors.surface, CircleShape).padding(2.dp),
                ) { SelectionMarker(selected) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = StarTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SongRowTitle(songBean)
                SongRowMetadata(songBean, showSource = false)
            }
            CompositionLocalProvider(LocalContentColor provides StarTheme.colors.onSurfaceVariant) {
                SongMoreButton(songBean)
            }
        }
    }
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
fun DeviceDownload.Active.progressLabel(): String {
    val value = percent
    if (value == 100) return stringResource(Res.string.download_saving)
    val label = stringResource(Res.string.song_tag_downloading)
    return if (value == null || value == 0) label else "$label $value%"
}

@Composable
private fun DownloadMetadataTag(song: SongBean) {
    when (val download = deviceDownloadFor(song)) {
        null -> Unit
        is DeviceDownload.Saved -> MetadataTag(stringResource(Res.string.song_tag_downloaded), Color(0xFF22A06B))
        is DeviceDownload.Active -> MetadataTag(download.progressLabel(), StarTheme.colors.primary)
    }
}

@Composable
private fun SongRowTitle(songBean: SongBean) {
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
}

@Composable
private fun SongRowMetadata(songBean: SongBean, showSource: Boolean = true) {
    val remote = songBean.sourceId != null && songBean.sourceId != LOCAL_MEDIA_SOURCE_ID
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (LocalUiSettings.current.showSoundQualityLabel && songBean.bitrate != null) {
            SoundQualityIcon(song = songBean)
        }
        if (showSource) SourceMetadataTag(songBean)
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
}
