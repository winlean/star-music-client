package com.zxhhyj.music.ui.screen.tagedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.zxhhyj.ui.basic.LinearProgressIndicator
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.music.domain.library.MediaDownloadController
import com.zxhhyj.music.domain.library.TagEditOutcome
import com.zxhhyj.music.domain.library.TagEditingService
import com.zxhhyj.sae.domain.model.media.DownloadState
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.tag_edit_cloud_hint
import com.zxhhyj.music.resources.tag_edit_downloading
import com.zxhhyj.music.resources.tag_edit_failed
import com.zxhhyj.music.resources.tag_edit_save
import com.zxhhyj.music.resources.tag_edit_saved
import com.zxhhyj.music.resources.tag_edit_saved_cache_only
import com.zxhhyj.music.resources.tag_edit_saving
import com.zxhhyj.music.resources.tag_edit_file_path
import com.zxhhyj.music.resources.tag_edit_file_size
import com.zxhhyj.music.resources.tag_edit_section_file
import com.zxhhyj.music.resources.tag_edit_source
import com.zxhhyj.music.resources.tag_edit_section_tags
import com.zxhhyj.music.resources.tag_edit_source_local
import com.zxhhyj.music.resources.tag_edit_source_remote
import com.zxhhyj.music.resources.tag_edit_title
import com.zxhhyj.music.resources.tag_edit_title_required
import com.zxhhyj.music.resources.tag_edit_unavailable
import com.zxhhyj.music.resources.tag_edit_unsupported
import com.zxhhyj.music.resources.tag_field_album
import com.zxhhyj.music.resources.tag_field_artist
import com.zxhhyj.music.resources.tag_field_genre
import com.zxhhyj.music.resources.tag_field_lyrics
import com.zxhhyj.music.resources.tag_field_title
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive

import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.ui.util.displayFilePath
import com.zxhhyj.sae.data.media.metadata.MetadataPatch
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppTextField
import com.zxhhyj.ui.basic.RoundColumn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * 歌曲标签编辑独立页：文件信息 + 标签表单 + 从文件重读 + 保存。 *
 * 写入严格走官方 TagLib；云端歌曲保存前先下载到缓存，成功结果会回写。 * Standalone tag editor: file info, tag form, reload from file and save. Writes go strictly through
 * official TagLib; cloud songs are downloaded to cache first and the result distinguishes uploaded vs
 * cache-only.
 */
@Composable
fun SongTagEditScreen(
    songBean: SongBean,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val stateKey = songBean.storageKey()
    var title by rememberComponentState("tagEditTitle:$stateKey") { songBean.songName }
    var artist by rememberComponentState("tagEditArtist:$stateKey") { songBean.artistName.orEmpty() }
    var album by rememberComponentState("tagEditAlbum:$stateKey") { songBean.albumName.orEmpty() }
    var genre by rememberComponentState("tagEditGenre:$stateKey") { songBean.genre.orEmpty() }
    var lyrics by rememberComponentState("tagEditLyrics:$stateKey") { songBean.lyric.orEmpty() }
    var saving by rememberComponentState("tagEditSaving:$stateKey") { false }
    var error by rememberComponentState<String?>("tagEditError:$stateKey") { null }

    val remote = songBean.sourceId != null && songBean.sourceId != LOCAL_MEDIA_SOURCE_ID
    val downloadStates by MediaDownloadController.states.collectAsState()
    val downloadState = downloadStates[MediaDownloadController.key(songBean)]
        ?: MediaDownloadController.stateOf(songBean)
    val colors = StarTheme.colors
    val titleRequiredMessage = stringResource(Res.string.tag_edit_title_required)

    if (saving) BlockPageNavigationWhileActive()

    fun save() {
        if (saving) return
        if (title.isBlank()) {
            error = titleRequiredMessage
            return
        }
        saving = true
        error = null
        scope.launch {
            try {
                val patch = MetadataPatch(
                    title = title,
                    artist = artist,
                    album = album,
                    genre = genre,
                    lyrics = lyrics,
                )
                when (val outcome = TagEditingService.edit(songBean, patch)) {
                    is TagEditOutcome.Success -> {
                        ComposeToast.postToast(
                            getString(
                                if (outcome.cachedOnly) Res.string.tag_edit_saved_cache_only
                                else Res.string.tag_edit_saved
                            )
                        )
                        onClose()
                    }

                    is TagEditOutcome.Unsupported -> {
                        error = getString(Res.string.tag_edit_unsupported) +
                            outcome.reason?.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()
                    }

                    TagEditOutcome.Unavailable -> {
                        error = getString(Res.string.tag_edit_unavailable)
                    }

                    is TagEditOutcome.Failure -> {
                        error = getString(Res.string.tag_edit_failed) + ": " + outcome.message
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: getString(Res.string.tag_edit_failed)
            } finally {
                saving = false
            }
        }
    }

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(
                title = { Text(stringResource(Res.string.tag_edit_title)) },
                trailingActions = {
                    TextButton(onClick = { save() }, enabled = !saving) {
                        Text(
                            text = stringResource(
                                if (saving) Res.string.tag_edit_saving else Res.string.tag_edit_save
                            ),
                            color = if (saving) colors.onSurfaceDisabled else colors.primary,
                        )
                    }
                },
            )
        },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            scrollbarInsets = insets,
            contentPadding = PaddingValues(
                top = insets.calculateTopPadding(),
                bottom = insets.calculateBottomPadding() +
                    StarTheme.spacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        ) {
            item(key = "header") {
                RoundColumn {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppAsyncImage(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedRectangle(StarTheme.shapes.cornerRadius)),
                            data = songBean.coverUrl,
                        )
                        Spacer(modifier = Modifier.width(StarTheme.spacing.lg))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
                        ) {
                            Text(
                                text = songBean.songName,
                                color = colors.onSurface,
                                style = StarTheme.typography.body,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = songBean.artistName ?: stringResource(Res.string.unknown),
                                color = colors.onSurfaceVariant,
                                style = StarTheme.typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = songBean.albumName.orEmpty(),
                                color = colors.onSurfaceVariant,
                                style = StarTheme.typography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (remote && downloadState !is DownloadState.Cached) {
                item(key = "download") {
                    RoundColumn {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                        ) {
                            when (val state = downloadState) {
                                is DownloadState.Downloading -> {
                                    LinearProgressIndicator(
                                        progress = state.fraction ?: 0f,
                                        modifier = Modifier.fillMaxWidth(),
                                        color = colors.primary,
                                    )
                                    Text(
                                        text = stringResource(Res.string.tag_edit_downloading) +
                                            state.fraction?.let { " ${(it * 100).toInt()}%" }.orEmpty(),
                                        color = colors.onSurfaceVariant,
                                        style = StarTheme.typography.caption,
                                    )
                                }

                                DownloadState.NotCached, is DownloadState.Failed -> {
                                    Text(
                                        text = stringResource(Res.string.tag_edit_cloud_hint),
                                        color = colors.onSurfaceVariant,
                                        style = StarTheme.typography.caption,
                                    )
                                }

                                DownloadState.Cached -> Unit
                            }
                        }
                    }
                }
            }

            item(key = "tags") {
                RoundColumn {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                    ) {
                        Text(
                            text = stringResource(Res.string.tag_edit_section_tags),
                            color = colors.onSurface,
                            style = StarTheme.typography.body,
                        )
                        TagField(
                            value = title,
                            onValueChange = { title = it },
                            label = stringResource(Res.string.tag_field_title),
                        )
                        TagField(
                            value = artist,
                            onValueChange = { artist = it },
                            label = stringResource(Res.string.tag_field_artist),
                        )
                        TagField(
                            value = album,
                            onValueChange = { album = it },
                            label = stringResource(Res.string.tag_field_album),
                        )
                        TagField(
                            value = genre,
                            onValueChange = { genre = it },
                            label = stringResource(Res.string.tag_field_genre),
                        )
                        Text(
                            text = stringResource(Res.string.tag_field_lyrics),
                            color = colors.onSurfaceVariant,
                            style = StarTheme.typography.caption,
                        )
                        AppTextField(
                            value = lyrics,
                            onValueChange = { lyrics = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 6,
                            maxLines = 12,
                        )
                    }
                }
            }

            item(key = "file") {
                RoundColumn {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                    ) {
                        Text(
                            text = stringResource(Res.string.tag_edit_section_file),
                            color = colors.onSurface,
                            style = StarTheme.typography.body,
                        )
                        InfoRow(
                            label = stringResource(Res.string.tag_edit_source),
                            value = if (remote) stringResource(Res.string.tag_edit_source_remote)
                            else stringResource(Res.string.tag_edit_source_local),
                        )
                        InfoRow(
                            label = stringResource(Res.string.tag_edit_file_path),
                            value = displayFilePath(songBean.data),
                            maxLines = 2,
                        )
                        InfoRow(
                            label = stringResource(Res.string.tag_edit_file_size),
                            value = formatSize(songBean.size),
                        )
                    }
                }
            }

            error?.let { message ->
                item(key = "error") {
                    Text(
                        text = message,
                        color = colors.error,
                        style = StarTheme.typography.caption,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = StarTheme.spacing.lg),
                    )
                }
            }
        }
    }
}

@Composable
private fun TagField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs)) {
        Text(
            text = label,
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        AppTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    maxLines: Int = 1,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.lg))
        Text(
            text = value,
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.caption,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val mb = bytes / (1024 * 1024)
    val tenth = (bytes % (1024 * 1024)) * 10 / (1024 * 1024)
    return if (mb > 0) "${mb}.${tenth} MB" else "${bytes / 1024} KB"
}
