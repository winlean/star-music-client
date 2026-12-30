package com.zxhhyj.music.ui.screen.playlistcnt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.domain.library.MediaReference
import com.zxhhyj.music.domain.library.UnavailableReason
import com.zxhhyj.music.domain.model.song.decodeSongKey
import com.zxhhyj.music.feature.playlist.impl.PlaylistDetailViewModel
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_material_play_arrow
import com.zxhhyj.music.resources.ic_material_playlist_play
import com.zxhhyj.music.resources.ic_material_remove
import com.zxhhyj.music.resources.no_playlist_songs
import com.zxhhyj.music.resources.play_all
import com.zxhhyj.music.resources.play_list
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.resources.source_error_not_found
import com.zxhhyj.music.resources.source_status_disabled
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.component.EmptyContent
import com.zxhhyj.music.ui.component.LibraryReadStatus
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.MusicPage
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppTopBar
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.groupedRoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 歌单详情：渲染每条歌单引用，包括不可用的曲目。 * Playlist detail: renders every playlist reference, including unavailable entries, and reports menu, playback, and removal intents.
 */
@Composable
fun PlayListCntScreen(
    viewModel: PlaylistDetailViewModel,
    id: String,
) {
    val state = viewModel.uiState.collectAsState().value
    if (state !is UiState.Content) {
        MusicPage(stringResource(Res.string.play_list)) { insets ->
            Box(Modifier.fillMaxSize().padding(insets)) {
                LibraryReadStatus(state, viewModel::retryLoad)
            }
        }
        return
    }

    val content = state.data
    if (content == null) {
        // 确认歌单确实不存在后，才返回列表。/ Return to the list only after confirming the playlist is missing.
        LaunchedEffect(id) { viewModel.backToPlaylistList() }
        return
    }

    val playListBean = content.playlist
    val references = content.references
    val firstSong = references.firstNotNullOfOrNull { (it as? MediaReference.Available)?.song }
    val unavailableCounts = references.filterIsInstance<MediaReference.Unavailable>()
        .groupingBy { it.reason.statusLabel() }
        .eachCount()
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppTopBar(title = { Text(text = playListBean.name) }, trailingActions = {
                AppIconButton(onClick = viewModel::openMenu) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                        contentDescription = null
                    )
                }
            }) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppAsyncImage(
                        modifier = Modifier.size(210.dp), data = firstSong?.coverUrl
                    )
                    Spacer(modifier = Modifier.height(StarTheme.sizes.itemVerticalPadding))
                    Text(
                        text = playListBean.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    for ((status, count) in unavailableCounts) {
                        val countLabel = pluralStringResource(Res.plurals.song_count, count, count)
                        Text(
                            text = "$countLabel · ${stringResource(status)}",
                            color = StarTheme.colors.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                    }
                    AppButton(onClick = viewModel::playAll, icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_play_arrow),
                            contentDescription = null
                        )
                    }, text = {
                        Text(text = stringResource(Res.string.play_all))
                    }, enabled = firstSong != null
                    )
                }
            }
        }) { insets ->
        if (references.isEmpty()) {
            EmptyContent(
                modifier = Modifier.fillMaxSize().padding(insets),
                title = stringResource(Res.string.no_playlist_songs),
                icon = Res.drawable.ic_material_playlist_play,
            )
            return@AppScaffold
        }
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(), contentPadding = insets) {
            groupedRoundColumn(references.withIndex().toList(), key = { "${it.index}:${it.value.key}" }) { _, row ->
                val (index, reference) = row
                val remove = { viewModel.removeReference(index, reference.key) }
                when (reference) {
                    is MediaReference.Available -> SongItem(
                        songBean = reference.song,
                        actions = { RemoveReferenceButton(remove) },
                        onClick = { viewModel.play(index, reference.key) },
                    )
                    is MediaReference.Unavailable -> UnavailableReferenceItem(reference, remove)
                }
            }
        }
    }
}

@Composable
private fun UnavailableReferenceItem(reference: MediaReference.Unavailable, remove: () -> Unit) {
    val itemKey = decodeSongKey(reference.key).second
    val name = itemKey.substringAfterLast('/').substringAfterLast('\\')
    Item(
        icon = { AppAsyncImage(modifier = Modifier.size(50.dp), data = null) },
        text = {
            Text(
                text = name.ifBlank { stringResource(Res.string.unknown) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subText = { Text(text = stringResource(reference.reason.statusLabel())) },
        actions = { RemoveReferenceButton(remove) },
        enabled = false,
        onClick = {},
    )
}

@Composable
private fun RemoveReferenceButton(remove: () -> Unit) {
    AppIconButton(onClick = remove) {
        Icon(
            imageVector = vectorResource(Res.drawable.ic_material_remove),
            contentDescription = stringResource(Res.string.delete),
        )
    }
}

private fun UnavailableReason.statusLabel(): StringResource = when (this) {
    UnavailableReason.SourceDisabled -> Res.string.source_status_disabled
    UnavailableReason.SourceMissing, UnavailableReason.ItemMissing -> Res.string.source_error_not_found
}
