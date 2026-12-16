package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import com.zxhhyj.ui.basic.ButtonDefaults
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.clear
import com.zxhhyj.music.resources.ic_material_remove
import com.zxhhyj.music.resources.play
import com.zxhhyj.music.resources.playback_queue
import com.zxhhyj.music.resources.playback_queue_empty
import com.zxhhyj.music.resources.playback_queue_position
import com.zxhhyj.music.resources.remove_from_queue
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppDivider
import com.zxhhyj.ui.basic.AppIconButton
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun PlaybackQueue(modifier: Modifier, playback: PlaybackSnapshot, active: Boolean) {
    val colors = StarTheme.colors
    val listState = rememberLazyListState()
    val queue = playback.queue
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.playback_queue),
                    color = colors.onSurface,
                    style = StarTheme.typography.bodyMedium,
                )
                if (playback.song != null && playback.index in queue.indices) {
                    Text(
                        text = stringResource(Res.string.playback_queue_position, playback.index + 1, queue.size),
                        color = colors.onSurfaceVariant,
                        style = StarTheme.typography.caption,
                    )
                }
            }
            TextButton(
                onClick = PlayerManager::clearPlayList,
                enabled = active && queue.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = colors.onSurfaceVariant,
                    disabledContentColor = colors.onSurfaceDisabled,
                ),
            ) {
                Text(stringResource(Res.string.clear), style = StarTheme.typography.label)
            }
        }
        AppDivider(color = colors.outline, modifier = Modifier.fillMaxWidth())
        if (queue.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(Res.string.playback_queue_empty),
                    color = colors.onSurfaceVariant,
                    style = StarTheme.typography.body,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(StarTheme.spacing.lg),
                )
            }
        } else {
            var queueItemHeightPx by remember { mutableStateOf(0) }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(vertical = StarTheme.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { itemIndex, song -> "$itemIndex|${song.sourceId}|${song.data}" },
                ) { itemIndex, song ->
                    PlaybackQueueItem(
                        song = song,
                        selected = itemIndex == playback.index,
                        enabled = active,
                        onPlay = { PlayerManager.play(queue, itemIndex) },
                        onRemove = { PlayerManager.removeQueueOccurrence(itemIndex, song) },
                        modifier = Modifier.onSizeChanged { queueItemHeightPx = it.height },
                    )
                }
            }

            // 与原项目一致：进入队列页时无动画居中，只有当前歌曲变化时才播放滚动动画。
            // Matches the original app: center instantly when entering, animate only when the current song changes.
            var positionedIndex by remember { mutableStateOf<Int?>(null) }
            LaunchedEffect(queue.size, playback.index) {
                if (playback.index !in queue.indices) return@LaunchedEffect
                snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it >= queue.size }
                val itemHeight = snapshotFlow { queueItemHeightPx }.first { it > 0 }
                val viewportHeight = listState.layoutInfo.viewportSize.height
                val centerOffset = -((viewportHeight - itemHeight) / 2)
                val previous = positionedIndex
                when {
                    previous == null -> listState.scrollToItem(playback.index, centerOffset)
                    previous != playback.index -> listState.animateScrollToItem(playback.index, centerOffset)
                    else -> Unit
                }
                positionedIndex = playback.index
            }
        }
    }
}

@Composable
internal fun PlaybackQueueItem(
    song: SongBean,
    selected: Boolean,
    enabled: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StarTheme.colors
    val playLabel = stringResource(Res.string.play)
    // 与原项目一致：播放层是深色沉浸背景，当前歌曲用白色 20% 遮罩标出，而不是主色染色。
    // Matches the original app: on the dark immersive player the current song uses a 20% white overlay, not an accent tint.
    val selectedBackground = colors.onArtwork.copy(alpha = 0.2f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
            .clip(StarTheme.shapes.card)
            .background(if (selected) selectedBackground else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = playLabel, onClick = onPlay)
            .padding(horizontal = StarTheme.spacing.md, vertical = StarTheme.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppAsyncImage(modifier = Modifier.size(StarTheme.sizes.detailBadge), data = song.coverUrl)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
        ) {
            Text(
                text = song.songName,
                color = colors.onSurface,
                style = StarTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val artistName = song.artistName
            if (!artistName.isNullOrBlank()) {
                Text(
                    text = artistName,
                    color = colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AppIconButton(
            onClick = onRemove,
            enabled = enabled,
            modifier = Modifier.size(StarTheme.sizes.actionLarge),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_remove),
                contentDescription = stringResource(Res.string.remove_from_queue),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(StarTheme.sizes.iconDefault),
            )
        }
    }
}
