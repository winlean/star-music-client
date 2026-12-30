package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.MediaSourceContent
import com.zxhhyj.music.feature.medialibrary.impl.MediaSourceViewModel
import com.zxhhyj.music.platform.rememberMediaPermissionState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.media_add_local
import com.zxhhyj.music.resources.source_deleted
import com.zxhhyj.music.resources.source_error_io
import com.zxhhyj.music.resources.source_error_unknown
import com.zxhhyj.music.resources.source_list_title
import com.zxhhyj.music.resources.source_more_actions
import com.zxhhyj.music.ui.component.ErrorContent
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.MusicPage
import com.zxhhyj.music.ui.dialog.NavidromeSourceDialog
import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.music.ui.component.MusicToast
import com.zxhhyj.ui.basic.DetailSectionTitle
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.LoadingContent
import com.zxhhyj.ui.basic.groupedRoundColumn
import com.zxhhyj.ui.basic.item.ItemSpacer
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

    val available = (uiState as? UiState.Content)?.data as? MediaSourceContent.Available
    val title = available?.source?.let { source ->
        sourceDisplayName(source).ifBlank { source.displayName }.ifBlank { "Star Music" }
    } ?: stringResource(Res.string.source_list_title)
    var showActions by remember(available?.source?.id) { mutableStateOf(false) }
    MusicPage(
        title = title,
        actions = {
            if (available != null) {
                AppIconButton(modifier = Modifier.size(48.dp), onClick = { showActions = true }) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                        contentDescription = stringResource(Res.string.source_more_actions, title),
                    )
                }
            }
        },
    ) { insets ->
        val modifier = Modifier.fillMaxSize().padding(insets)
        when (val state = uiState) {
            UiState.Idle, UiState.Loading -> LoadingContent(modifier)
            is UiState.Error -> ErrorContent(
                modifier = modifier,
                message = stringResource(
                    if (state.kind == ErrorKind.Storage) Res.string.source_error_io else Res.string.source_error_unknown,
                ),
                onRetry = MediaLibraryController::retryLoad,
            )
            is UiState.Content -> when (val content = state.data) {
                MediaSourceContent.Missing -> LaunchedEffect(viewModel, sourceId) { viewModel.sourceMissing() }
                is MediaSourceContent.Available -> MediaSourceDetail(
                    content = content,
                    viewModel = viewModel,
                    sourceActions = sourceActions.filter { it.supportedByPicker() },
                    importingLocal = importingLocal,
                    insets = insets,
                    displayName = title,
                    showActions = showActions,
                    dismissActions = { showActions = false },
                )
            }
        }
    }
}

@Composable
private fun MediaSourceDetail(
    content: MediaSourceContent.Available,
    viewModel: MediaSourceViewModel,
    sourceActions: List<MediaSourceAction>,
    importingLocal: Boolean,
    insets: PaddingValues,
    displayName: String,
    showActions: Boolean,
    dismissActions: () -> Unit,
) {
    val source = content.source
    val songs = content.songs
    val scope = rememberCoroutineScope()
    var changingEnabled by remember(source.id) { mutableStateOf(false) }
    val controls = SourceDetailControls(
        source, sourceActions,
        scanning = content.state?.status == MediaLibraryController.STATUS_SYNCING,
        importingLocal = importingLocal,
        changingEnabled = changingEnabled,
    )
    var pendingLocalScan by remember(source.id) { mutableStateOf(false) }
    val mediaPermission = if (controls.isLocal && controls.canScan) rememberMediaPermissionState() else null
    var showEdit by remember(source.id) { mutableStateOf(false) }
    var showDelete by remember(source.id) { mutableStateOf(false) }
    val isCloud = source.providerType == MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD

    fun scan() {
        if (!controls.canStartScan) return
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

    fun setEnabled(enabled: Boolean) {
        if (controls.busy || changingEnabled || source.enabled == enabled) return
        changingEnabled = true
        scope.launch {
            try {
                runSourceChange { viewModel.setEnabled(enabled) }
            } finally {
                changingEnabled = false
            }
        }
    }
    MusicLazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = insets,
    ) {
        item(key = "overview") {
            SourceOverview(
                content = content,
                controls = controls,
                onScan = { scan() },
                onEnable = { setEnabled(true) },
            )
        }
        if (controls.showImports) {
            item(key = "local-import") {
                DetailSectionTitle(stringResource(Res.string.media_add_local))
                LocalMediaImportCard(scope = scope, actions = controls.imports, enabled = !controls.busy)
            }
        }
        if (source.enabled && songs.isNotEmpty()) {
            item(key = "songs-title") {
                SourceSongsHeading(onPlay = { viewModel.play(songs) })
            }
            groupedRoundColumn(songs, key = { it.data }) { index, song ->
                SongItem(songBean = song) { viewModel.play(songs, index) }
            }
        }
        item(key = "bottom-space") { ItemSpacer() }
    }

    if (showActions) {
        SourceActionsDialog(
            source = source,
            songCount = songs.size,
            canSync = controls.canStartScan,
            canChangeEnabled = !controls.busy,
            onSync = {
                dismissActions()
                scan()
            },
            onEdit = {
                dismissActions()
                if (isCloud) viewModel.openAccount() else showEdit = true
            },
            onDelete = {
                dismissActions()
                showDelete = true
            },
            onSetEnabled = { enabled ->
                dismissActions()
                setEnabled(enabled)
            },
            onDismiss = dismissActions,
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
                if (removed) MusicToast.success(getString(Res.string.source_deleted))
                removed
            },
            onDismiss = { showDelete = false },
        )
    }
}
