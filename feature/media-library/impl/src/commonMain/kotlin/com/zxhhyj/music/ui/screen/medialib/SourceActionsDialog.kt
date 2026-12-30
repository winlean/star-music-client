package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.resources.ic_material_library_music
import com.zxhhyj.music.resources.ic_material_person
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_visibility
import com.zxhhyj.music.resources.ic_material_visibility_off
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.resources.source_action_delete
import com.zxhhyj.music.resources.source_action_edit
import com.zxhhyj.music.resources.source_action_manage_account
import com.zxhhyj.music.resources.source_action_open
import com.zxhhyj.music.resources.source_action_rescan
import com.zxhhyj.music.resources.source_action_sync
import com.zxhhyj.music.resources.source_cloud_enabled_hint
import com.zxhhyj.music.resources.source_delete_message
import com.zxhhyj.music.resources.source_delete_title
import com.zxhhyj.music.resources.source_enabled_hint
import com.zxhhyj.music.resources.source_enabled_title
import com.zxhhyj.music.resources.source_status_disabled
import com.zxhhyj.music.ui.dialog.SourceIconTile
import com.zxhhyj.music.ui.dialog.SourceMenuGroup
import com.zxhhyj.music.ui.dialog.SourceMenuSheet
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.ui.basic.AppAlertDialog
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.ButtonDefaults
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSwitcher
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** Both the source list and detail page use the same provider-specific actions. */
@Composable
internal fun SourceActionsDialog(
    source: MediaSource,
    songCount: Int,
    canSync: Boolean,
    canChangeEnabled: Boolean,
    onSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpen: (() -> Unit)? = null,
) {
    val isCloud = source.providerType == MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD
    val isNavidrome = source.providerType == MediaLibraryController.PROVIDER_NAVIDROME
    val count = if (source.enabled) pluralStringResource(Res.plurals.song_count, songCount, songCount)
        else stringResource(Res.string.source_status_disabled)
    val name = sourceDisplayName(source)
    val provider = sourceProviderLabel(source)
    SourceMenuSheet(
        key = "source-actions",
        visible = true,
        title = name,
        subtitle = if (isNavidrome && provider != name) "$provider · $count" else count,
        leading = { SourceIconTile(icon = providerIcon(source), tint = providerTint(source.providerType)) },
        onDismiss = onDismiss,
    ) {
        if (onOpen != null || canSync || isCloud || isNavidrome) {
            SourceMenuGroup {
                if (onOpen != null) {
                    ItemArrowRight(
                        icon = { ActionIcon(Res.drawable.ic_material_library_music) },
                        text = { Text(stringResource(Res.string.source_action_open)) },
                        subText = {},
                        onClick = onOpen,
                    )
                }
                if (canSync) {
                    if (onOpen != null) ItemDivider()
                    Item(
                        icon = { ActionIcon(Res.drawable.ic_material_refresh) },
                        text = {
                            val label = if (source.id == LOCAL_MEDIA_SOURCE_ID) Res.string.source_action_rescan
                                else Res.string.source_action_sync
                            Text(stringResource(label))
                        },
                        subText = {},
                        onClick = onSync,
                    )
                }
                if (isCloud || isNavidrome) {
                    if (onOpen != null || canSync) ItemDivider()
                    val icon = if (isCloud) Res.drawable.ic_material_person else Res.drawable.ic_material_edit
                    val label = if (isCloud) Res.string.source_action_manage_account else Res.string.source_action_edit
                    ItemArrowRight(
                        icon = { ActionIcon(icon) },
                        text = { Text(stringResource(label)) },
                        subText = {},
                        onClick = onEdit,
                    )
                }
            }
        }
        SourceMenuGroup {
            ItemSwitcher(
                icon = {
                    ActionIcon(if (source.enabled) Res.drawable.ic_material_visibility else Res.drawable.ic_material_visibility_off)
                },
                text = { Text(stringResource(Res.string.source_enabled_title)) },
                subText = {
                    Text(stringResource(if (isCloud) Res.string.source_cloud_enabled_hint else Res.string.source_enabled_hint))
                },
                enabled = canChangeEnabled,
                checked = source.enabled,
                onCheckedChange = onSetEnabled,
            )
        }
        if (isNavidrome) {
            SourceMenuGroup {
                Item(
                    icon = { ActionIcon(Res.drawable.ic_material_delete, StarTheme.colors.error) },
                    text = { Text(stringResource(Res.string.source_action_delete), color = StarTheme.colors.error) },
                    subText = {},
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun ActionIcon(icon: DrawableResource, tint: Color = StarTheme.colors.onSurfaceVariant) {
    Box(Modifier.size(StarTheme.sizes.actionCompact), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = vectorResource(icon),
            contentDescription = null,
            modifier = Modifier.size(StarTheme.sizes.iconDefault),
            tint = tint,
        )
    }
}

/**
 * 删除来源的二次确认；删除动作由调用方决定成功与否，失败时保留弹窗。
 * Destructive confirmation; the caller owns the operation and the dialog stays open on failure.
 */
@Composable
fun DeleteSourceDialog(
    sourceName: String,
    onConfirm: suspend () -> Boolean,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(Res.string.source_delete_title)) },
        text = { Text(stringResource(Res.string.source_delete_message, sourceName)) },
        confirmButton = {
            Button(
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = StarTheme.colors.error,
                    contentColor = StarTheme.colors.onError,
                ),
                onClick = {
                    scope.launch {
                        busy = true
                        if (onConfirm()) onDismiss() else busy = false
                    }
                },
            ) { Text(stringResource(Res.string.delete)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}
