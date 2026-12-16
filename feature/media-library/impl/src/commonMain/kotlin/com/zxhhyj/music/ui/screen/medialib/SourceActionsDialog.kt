package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.platform.PlatformBackHandler
import com.zxhhyj.music.ui.dialog.SourceIconTile
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cancel
import com.zxhhyj.music.resources.close
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.ic_material_clear
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.resources.ic_material_hide_source
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_source
import com.zxhhyj.music.resources.source_action_delete
import com.zxhhyj.music.resources.source_action_open
import com.zxhhyj.music.resources.source_action_sync
import com.zxhhyj.music.resources.source_delete_message
import com.zxhhyj.music.resources.source_delete_title
import com.zxhhyj.music.resources.source_enabled_hint
import com.zxhhyj.music.resources.source_enabled_title
import com.zxhhyj.ui.basic.AppAlertDialog
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppSwitch
import com.zxhhyj.ui.basic.BottomSheetProperties
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.ButtonDefaults
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.SheetHost
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 单个来源的操作面板。
 *
 * 不再用白底下拉菜单，而是与「添加音乐」一致的底部 Sheet：圆角、图标块、音调色卡片，
 * 让来源操作看起来仍属于 Star Music，而不是系统上下文菜单。
 * A source action panel. It is a bottom sheet in the same visual language as "add music"
 * (rounded corners, icon tiles, tonal cards) instead of a plain white context menu.
 */
@Composable
fun SourceActionsDialog(
    sourceName: String,
    sourceSubtitle: String = "",
    sourceIcon: DrawableResource = Res.drawable.ic_material_source,
    sourceTint: Color = StarTheme.colors.primary,
    canSync: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    editLabel: String,
    editIcon: DrawableResource = Res.drawable.ic_material_edit,
    enabled: Boolean,
    onSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpen: (() -> Unit)? = null,
) {
    PlatformBackHandler(enabled = true, onBack = onDismiss)
    val currentOnSync by rememberUpdatedState(onSync)
    val currentOnEdit by rememberUpdatedState(onEdit)
    val currentOnDelete by rememberUpdatedState(onDelete)
    val currentOnSetEnabled by rememberUpdatedState(onSetEnabled)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnOpen by rememberUpdatedState(onOpen)

    SheetHost(
        item = Unit,
        itemKey = { "source-actions" },
        onDismissRequest = { currentOnDismiss() },
        closeLabel = stringResource(Res.string.close),
        properties = BottomSheetProperties(skipHalfExpanded = true),
        sheetLayoutModifier = Modifier.fillMaxWidth(),
    ) {
        SourceActionsSheetContent(
            sourceName = sourceName,
            sourceSubtitle = sourceSubtitle,
            sourceIcon = sourceIcon,
            sourceTint = sourceTint,
            canSync = canSync,
            canEdit = canEdit,
            canDelete = canDelete,
            editLabel = editLabel,
            editIcon = editIcon,
            enabled = enabled,
            onSync = { currentOnSync() },
            onEdit = { currentOnEdit() },
            onDelete = { currentOnDelete() },
            onSetEnabled = { currentOnSetEnabled(it) },
            onOpen = currentOnOpen,
            onDismiss = { currentOnDismiss() },
        )
    }
}

@Composable
private fun SourceActionsSheetContent(
    sourceName: String,
    sourceSubtitle: String,
    sourceIcon: DrawableResource,
    sourceTint: Color,
    canSync: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    editLabel: String,
    editIcon: DrawableResource,
    enabled: Boolean,
    onSync: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onOpen: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = StarTheme.spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(StarTheme.colors.onSurfaceVariant.copy(alpha = 0.3f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        ) {
            SourceIconTile(icon = sourceIcon, tint = sourceTint, size = 52.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs)) {
                Text(
                    text = sourceName,
                    style = StarTheme.typography.sectionTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sourceSubtitle.isNotBlank()) {
                    Text(
                        text = sourceSubtitle,
                        style = StarTheme.typography.caption,
                        color = StarTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AppIconButton(modifier = Modifier.size(40.dp), onClick = onDismiss) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_clear),
                    contentDescription = stringResource(Res.string.close),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StarTheme.spacing.lg)
                .padding(bottom = StarTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        ) {
            val actions = buildList {
                if (onOpen != null) add(SourceActionItem(Res.drawable.ic_material_source, stringResource(Res.string.source_action_open), sourceTint, onOpen))
                if (canSync) add(SourceActionItem(Res.drawable.ic_material_refresh, stringResource(Res.string.source_action_sync), sourceTint, onSync))
                if (canEdit) add(SourceActionItem(editIcon, editLabel, sourceTint, onEdit))
                if (canDelete) add(SourceActionItem(Res.drawable.ic_material_delete, stringResource(Res.string.source_action_delete), StarTheme.colors.error, onDelete))
            }
            if (actions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md)) {
                    actions.chunked(2).forEach { rowActions ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                        ) {
                            rowActions.forEach { action ->
                                SourceActionCard(
                                    action = action,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                            if (rowActions.size == 1) Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            AppCard(
                backgroundColor = StarTheme.colors.surface,
                shape = StarTheme.shapes.button,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                ) {
                    SourceIconTile(
                        icon = Res.drawable.ic_material_hide_source,
                        tint = if (enabled) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs)) {
                        Text(text = stringResource(Res.string.source_enabled_title), style = StarTheme.typography.labelStrong)
                        Text(
                            text = stringResource(Res.string.source_enabled_hint),
                            style = StarTheme.typography.caption,
                            color = StarTheme.colors.onSurfaceVariant,
                        )
                    }
                    AppSwitch(checked = enabled, onCheckedChange = onSetEnabled)
                }
            }
        }
    }
}

private data class SourceActionItem(
    val icon: DrawableResource,
    val label: String,
    val tint: Color,
    val onClick: () -> Unit,
)

@Composable
private fun SourceActionCard(action: SourceActionItem, modifier: Modifier = Modifier) {
    val destructive = action.tint == StarTheme.colors.error
    AppCard(
        backgroundColor = if (destructive) StarTheme.colors.errorContainer else StarTheme.colors.surface,
        shape = StarTheme.shapes.button,
        modifier = modifier.clickable(onClick = action.onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(StarTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
        ) {
            SourceIconTile(icon = action.icon, tint = action.tint, size = 44.dp)
            Text(
                text = action.label,
                style = StarTheme.typography.labelStrong,
                color = if (destructive) StarTheme.colors.error else StarTheme.colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
