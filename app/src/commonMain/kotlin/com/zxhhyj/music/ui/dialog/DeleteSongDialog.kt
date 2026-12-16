package com.zxhhyj.music.ui.dialog

import com.zxhhyj.music.domain.library.MediaLibraryController

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import com.zxhhyj.ui.basic.ButtonDefaults
import com.zxhhyj.ui.basic.LinearProgressIndicator
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.delete_from_media_library
import com.zxhhyj.music.resources.delete_from_server
import com.zxhhyj.music.resources.delete_song_explanation
import com.zxhhyj.music.resources.delete_song_keeps_local_copy
import com.zxhhyj.music.resources.delete_song_failed
import com.zxhhyj.music.resources.delete_song_remote_hint
import com.zxhhyj.music.resources.delete_song_working
import com.zxhhyj.music.resources.permanent_delete
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.YesNoDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

/** 关闭仅针对本次弹窗，文件删除在后台执行；失败保留选项且不冒充成功。 / Dismiss only this dialog entry, delete files off the UI thread, and retain the dialog with feedback on failure. */
@Composable
fun DeleteSongDialog(
    songBean: SongBean,
) {
    val actions = LocalOverlayActions.current
    val coroutineScope = rememberCoroutineScope()
    val entryId = remember(songBean) {
        actions.dialogEntryId
    }
    val sheetEntryId = remember(songBean) {
        actions.sheetEntryId
    }
    var deleting by rememberComponentState("deleting") { false }
    var failed by rememberComponentState("failed") { false }
    val isLocal = songBean.sourceId == null || songBean.sourceId == LOCAL_MEDIA_SOURCE_ID
    val canDeleteRemote = !isLocal && MediaLibraryController.canDeleteFromSource(songBean)
    val colors = StarTheme.colors
    if (deleting) BlockPageNavigationWhileActive()

    fun dismissOwnEntry() {
        if (!deleting) actions.dismissDialog(entryId)
    }

    fun finishRemoval() {
        if (actions.dismissDialog(entryId) && actions.sheetEntryId == sheetEntryId) actions.dismissSheet()
    }

    /** 远端源删除：先删服务器文件，成功后再移除索引。 / Remote delete: remove the file first, then the index row. */
    fun removeFromServer() {
        if (deleting) return
        deleting = true
        failed = false
        coroutineScope.launch {
            try {
                when (MediaLibraryController.deleteFromSource(songBean)) {
                    is ProviderResult.Success -> finishRemoval()
                    is ProviderResult.Failure -> failed = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                deleting = false
            }
        }
    }

    fun remove(permanently: Boolean) {
        if (deleting || (permanently && !isLocal)) return
        deleting = true
        failed = false
        coroutineScope.launch {
            try {
                val removed = if (permanently) MediaLibraryController.deleteLocalFile(songBean) else {
                    MediaLibraryController.removeSongs(listOf(songBean))
                    true
                }
                if (removed) finishRemoval() else failed = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                deleting = false
            }
        }
    }

    YesNoDialog(
        onDismissRequest = ::dismissOwnEntry,
        properties = DialogProperties(
            dismissOnBackPress = !deleting,
            dismissOnClickOutside = !deleting,
        ),
        title = stringResource(Res.string.delete),
        positive = {},
        negative = {
            TextButton(
                onClick = ::dismissOwnEntry,
                enabled = !deleting,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
            ) {
                Text(stringResource(Res.string.cancel))
            }
        },
    ) {
        Text(
            text = "\"${songBean.songName}\"",
            color = colors.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(Res.string.delete_song_explanation),
            color = colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        if (canDeleteRemote) {
            Text(
                text = stringResource(Res.string.delete_song_keeps_local_copy),
                color = colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
            )
        }
        TextButton(
            onClick = { remove(permanently = false) },
            modifier = Modifier.fillMaxWidth().heightIn(min = StarTheme.sizes.buttonMinHeight),
            enabled = !deleting,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
        ) {
            Text(stringResource(Res.string.delete_from_media_library))
        }
        if (isLocal) {
            TextButton(
                onClick = { remove(permanently = true) },
                modifier = Modifier.fillMaxWidth().heightIn(min = StarTheme.sizes.buttonMinHeight),
                enabled = !deleting,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
            ) {
                Text(stringResource(if (deleting) Res.string.delete_song_working else Res.string.permanent_delete))
            }
        } else if (canDeleteRemote) {
            TextButton(
                onClick = ::removeFromServer,
                modifier = Modifier.fillMaxWidth().heightIn(min = StarTheme.sizes.buttonMinHeight),
                enabled = !deleting,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
            ) {
                Text(stringResource(if (deleting) Res.string.delete_song_working else Res.string.delete_from_server))
            }
        } else {
            Text(
                text = stringResource(Res.string.delete_song_remote_hint),
                color = colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
            )
        }
        if (deleting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primary)
        }
        if (failed) {
            Text(text = stringResource(Res.string.delete_song_failed), color = colors.error)
        }
    }
}
