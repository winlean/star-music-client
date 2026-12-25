package com.zxhhyj.music.ui.screen.medialib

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.music.platform.rememberMediaPermissionState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_play_arrow
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_material_person
import com.zxhhyj.music.resources.local_source_empty_hint
import com.zxhhyj.music.resources.nothing
import com.zxhhyj.music.resources.play_all
import com.zxhhyj.music.resources.source_disabled_hint
import com.zxhhyj.music.resources.source_empty_hint
import com.zxhhyj.music.resources.source_error_io
import com.zxhhyj.music.resources.source_error_unknown
import com.zxhhyj.music.resources.source_list_title
import com.zxhhyj.music.resources.detail_stats_duration
import com.zxhhyj.music.resources.detail_stats_source
import com.zxhhyj.music.resources.detail_stats_songs
import com.zxhhyj.music.resources.stats_songs
import com.zxhhyj.music.resources.source_refresh_description
import com.zxhhyj.music.resources.source_action_edit
import com.zxhhyj.music.resources.source_action_manage_account
import com.zxhhyj.music.resources.source_deleted
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.ErrorContent
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.ui.dialog.NavidromeSourceDialog
import com.zxhhyj.ui.basic.LoadingContent
import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.music.ui.feature.MediaSourceActionKind
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive
import com.zxhhyj.music.domain.library.MediaSourceContent
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.feature.medialibrary.impl.MediaSourceViewModel
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppSwitch
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.ui.basic.DetailSectionTitle
import com.zxhhyj.ui.basic.DetailStats
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.groupedRoundColumn
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.music.ui.dialog.SourceIconTile
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 共用的来源详情布局；只有本地扫描需要平台媒体权限。/ Shared source-detail layout; only local scanning requires platform media permission. */
@Composable
fun MediaSourceScreen(
    viewModel: MediaSourceViewModel,
    sourceId: String,
    sourceActions: List<MediaSourceAction>,
) {
    val uiState by key(viewModel) {
        remember { viewModel.uiState }.collectAsState(UiState.Loading)
    }
    val importingLocal by viewModel.importingLocal.collectAsState()
    if (importingLocal) BlockPageNavigationWhileActive()

    when (val state = uiState) {
        UiState.Idle, UiState.Loading -> MediaSourceIndexStatus()
        is UiState.Error -> MediaSourceIndexStatus(state.kind)
        is UiState.Content -> when (val content = state.data) {
            MediaSourceContent.Missing -> LaunchedEffect(viewModel, sourceId) { viewModel.sourceMissing() }
            is MediaSourceContent.Available -> MediaSourceDetail(
                content = content,
                viewModel = viewModel,
                sourceActions = sourceActions,
                importingLocal = importingLocal,
            )
        }
    }
}

@Composable
private fun MediaSourceIndexStatus(error: ErrorKind? = null) {
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { AppCenterTopBar(title = { Text(stringResource(Res.string.source_list_title)) }) },
    ) { insets ->
        val modifier = Modifier.fillMaxSize().padding(insets)
        when (error) {
            null -> LoadingContent(modifier)
            ErrorKind.Storage -> ErrorContent(modifier, stringResource(Res.string.source_error_io))
            ErrorKind.Unknown -> ErrorContent(modifier, stringResource(Res.string.source_error_unknown))
        }
    }
}

@Composable
private fun MediaSourceDetail(
    content: MediaSourceContent.Available,
    viewModel: MediaSourceViewModel,
    sourceActions: List<MediaSourceAction>,
    importingLocal: Boolean,
) {
    val source = content.source
    val songs = content.songs
    val scope = rememberCoroutineScope()
    val isLocal = source.id == LOCAL_MEDIA_SOURCE_ID
    val actions = sourceActions.filter { it.providerType == source.providerType }
    val canScan = actions.any { action ->
        when (action.kind) {
            MediaSourceActionKind.LocalScan -> isLocal
            MediaSourceActionKind.Navidrome,
            MediaSourceActionKind.StarMusicCloud -> !isLocal
            else -> false
        }
    }
    val canImportLocal = isLocal && actions.any {
        it.kind == MediaSourceActionKind.LocalFiles || it.kind == MediaSourceActionKind.LocalDirectory
    }
    val sourceBusy = content.isScanningState || (isLocal && importingLocal)
    val canStartScan = canScan && source.enabled && !sourceBusy
    var pendingLocalScan by remember(source.id) { mutableStateOf(false) }
    val mediaPermission = if (isLocal && canScan) rememberMediaPermissionState() else null
    val displayName = sourceDisplayName(source).ifBlank { source.displayName }.ifBlank { "Star Music" }
    var showActions by remember(source.id) { mutableStateOf(false) }
    var showEdit by remember(source.id) { mutableStateOf(false) }
    var showDelete by remember(source.id) { mutableStateOf(false) }
    val isCloud = source.providerType == MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD
    val isConfigurable = source.providerType == MediaLibraryController.PROVIDER_NAVIDROME
    val canEdit = isConfigurable || isCloud
    val canDelete = isConfigurable

    fun scan() {
        if (!canStartScan) return
        if (mediaPermission != null && !mediaPermission.granted) {
            pendingLocalScan = true
            mediaPermission.request()
            return
        }
        scope.launch { postScanFeedback(viewModel.scan(fullRescan = true)) }
    }

    LaunchedEffect(pendingLocalScan, mediaPermission?.granted) {
        if (pendingLocalScan && mediaPermission?.granted == true) {
            pendingLocalScan = false
            scan()
        }
    }

    val setEnabled: (Boolean) -> Unit = { enabled ->
        scope.launch { runSourceChange { viewModel.setEnabled(enabled) } }
    }
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(
                title = {
                    Text(
                        text = displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingActions = {
                    if (canScan) AppIconButton(
                        modifier = Modifier.size(40.dp),
                        enabled = canStartScan,
                        onClick = { scan() },
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_refresh),
                            contentDescription = stringResource(
                                Res.string.source_refresh_description,
                                displayName,
                            ),
                        )
                    }
                    AppIconButton(
                        modifier = Modifier.size(40.dp),
                        onClick = { showActions = true },
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                            contentDescription = displayName,
                        )
                    }
                },
            )
        },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = insets,
        ) {
            item(key = "header") {
                MediaSourceHeader(
                    source = source,
                    content = content,
                    displayName = displayName,
                    sourceBusy = sourceBusy,
                    onPlay = { viewModel.play(songs) },
                    onSetEnabled = setEnabled,
                )
            }
            if (songs.isNotEmpty()) {
                item(key = "songs-title") {
                    DetailSectionTitle(stringResource(Res.string.stats_songs))
                }
            }
            if (canImportLocal) {
                item { ItemSpacer() }
                item { LocalMediaImportCard(scope = scope, enabled = source.enabled && !sourceBusy) }
            }
            item { ItemSpacer() }
            when {
                !source.enabled -> item {
                    MediaSourceEmptyMessage(stringResource(Res.string.source_disabled_hint))
                }

                songs.isEmpty() -> item {
                    MediaSourceEmptyMessage(
                        stringResource(
                            when {
                                canImportLocal -> Res.string.local_source_empty_hint
                                canScan -> Res.string.source_empty_hint
                                else -> Res.string.nothing
                            }
                        )
                    )
                }

                else -> groupedRoundColumn(songs, key = { it.data }) { index, song ->
                    SongItem(songBean = song) { viewModel.play(songs, index) }
                }
            }
        }
    }

    if (showActions) {
        SourceActionsDialog(
            sourceName = displayName,
            sourceSubtitle = sourceProviderLabel(source),
            sourceIcon = providerIcon(source),
            sourceTint = providerTint(source),
            canSync = canStartScan,
            canEdit = canEdit,
            canDelete = canDelete,
            editLabel = stringResource(
                if (isCloud) Res.string.source_action_manage_account else Res.string.source_action_edit,
            ),
            editIcon = if (isCloud) Res.drawable.ic_material_person else Res.drawable.ic_material_edit,
            enabled = source.enabled,
            onSync = {
                showActions = false
                scan()
            },
            onEdit = {
                showActions = false
                if (isCloud) viewModel.openAccount() else showEdit = true
            },
            onDelete = {
                showActions = false
                showDelete = true
            },
            onSetEnabled = { enabled ->
                showActions = false
                setEnabled(enabled)
            },
            onDismiss = { showActions = false },
        )
    }

    if (showEdit) {
        when (source.providerType) {
            MediaLibraryController.PROVIDER_NAVIDROME -> NavidromeSourceDialog(
                source = source,
                onDismiss = { showEdit = false },
            )
        }
    }

    if (showDelete) {
        DeleteSourceDialog(
            sourceName = displayName,
            onConfirm = {
                val removed = runSourceChange { viewModel.removeSource() }
                // 目录刷新后页面会自己收到 Missing 并关闭；这里只提示结果，避免重复出栈。
                // The catalog refresh closes this page through Missing; only report the result here to avoid a double pop.
                if (removed) ComposeToast.postToast(getString(Res.string.source_deleted))
                removed
            },
            onDismiss = { showDelete = false },
        )
    }
}

@Composable
private fun MediaSourceHeader(
    source: MediaSource,
    content: MediaSourceContent.Available,
    displayName: String,
    sourceBusy: Boolean,
    onPlay: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    val songs = content.songs
    val duration = songs.sumOf { it.duration ?: 0L }
    val statusColor = when {
        !source.enabled -> StarTheme.colors.onSurfaceVariant
        content.isScanningState -> StarTheme.colors.primary
        content.state?.status == MediaLibraryController.STATUS_ERROR -> StarTheme.colors.error
        else -> StarTheme.colors.onSurfaceVariant
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        SourceIconTile(
            icon = providerIcon(source),
            tint = providerTint(source),
            size = 96.dp,
        )
        Spacer(Modifier.height(StarTheme.spacing.xs))
        Text(
            text = displayName,
            color = StarTheme.colors.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sourceProviderLabel(source),
            color = StarTheme.colors.primary,
            style = StarTheme.typography.caption,
        )
        DetailStats(
            songs.size.toString() to stringResource(Res.string.detail_stats_songs),
            duration.toTimeString() to stringResource(Res.string.detail_stats_duration),
            sourceProviderLabel(source) to stringResource(Res.string.detail_stats_source),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = StarTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = sourceStatusText(source, content.state),
                modifier = Modifier.weight(1f),
                color = statusColor,
                style = StarTheme.typography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (content.isScanningState || sourceBusy) {
                MediaSourceRowProgress()
            } else {
                AppSwitch(checked = source.enabled, onCheckedChange = onSetEnabled)
            }
        }
        AppButton(
            modifier = Modifier.padding(top = StarTheme.spacing.xs),
            onClick = onPlay,
            enabled = source.enabled && songs.isNotEmpty(),
            icon = {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_play_arrow),
                    contentDescription = null,
                    modifier = Modifier.size(StarTheme.sizes.iconDefault),
                )
            },
            text = { Text(stringResource(Res.string.play_all)) },
        )
    }
}

@Composable
private fun MediaSourceRowProgress() {
    CircularProgressIndicator(
        modifier = Modifier.size(StarTheme.sizes.icon),
        strokeWidth = StarTheme.spacing.xxs,
        color = StarTheme.colors.primary,
    )
}

@Composable
private fun MediaSourceEmptyMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 与卡片同样的左右留白，提示文字才不会比列表内容更靠外。
            // Same gutter as the cards so the hint lines up with the list content.
            .padding(
                horizontal = adaptiveContentHorizontalPadding,
                vertical = StarTheme.spacing.huge,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = StarTheme.colors.onSurfaceVariant,
        )
    }
}

private val MediaSourceContent.Available.isScanningState: Boolean
    get() = state?.status == com.zxhhyj.music.domain.library.MediaLibraryController.STATUS_SYNCING
