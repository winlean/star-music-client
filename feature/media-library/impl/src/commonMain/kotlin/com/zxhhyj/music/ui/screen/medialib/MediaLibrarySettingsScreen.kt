package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.music.platform.mediaFilePicker
import com.zxhhyj.music.platform.rememberMediaPermissionState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.exclude_songs_under_one_minute
import com.zxhhyj.music.resources.hidden_songs
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_filter_alt
import com.zxhhyj.music.resources.ic_material_hide_source
import com.zxhhyj.music.resources.ic_material_keyboard_arrow_right
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_cloud_download
import com.zxhhyj.music.resources.ic_material_library_music
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.resources.ic_material_more_vert
import com.zxhhyj.music.resources.ic_material_person
import com.zxhhyj.music.resources.ic_material_source
import com.zxhhyj.music.resources.media_add_music
import com.zxhhyj.music.resources.media_add_music_hint
import com.zxhhyj.music.resources.source_action_edit
import com.zxhhyj.music.resources.source_action_manage_account
import com.zxhhyj.music.resources.source_deleted
import com.zxhhyj.music.resources.time_days_ago
import com.zxhhyj.music.resources.time_hours_ago
import com.zxhhyj.music.resources.time_just_now
import com.zxhhyj.music.resources.time_minutes_ago
import com.zxhhyj.music.resources.library_options
import com.zxhhyj.music.resources.local_import_files
import com.zxhhyj.music.resources.local_import_files_hint
import com.zxhhyj.music.resources.media_library_settings
import com.zxhhyj.music.resources.media_section_manage
import com.zxhhyj.music.resources.media_section_sources
import com.zxhhyj.music.resources.nothing
import com.zxhhyj.music.resources.song_count_short
import com.zxhhyj.music.resources.source_error_io
import com.zxhhyj.music.resources.source_refresh_all
import com.zxhhyj.music.resources.source_refresh_all_hint
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.ErrorContent
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.ui.basic.LoadingContent
import com.zxhhyj.music.ui.dialog.AddMediaSourceSheet
import com.zxhhyj.music.ui.dialog.AddMediaSourceOption
import com.zxhhyj.music.ui.dialog.SourceIconTile
import com.zxhhyj.music.ui.dialog.NavidromeSourceDialog
import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.music.ui.feature.MediaSourceActionKind
import com.zxhhyj.music.ui.model.ErrorKind
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive
import com.zxhhyj.music.feature.medialibrary.impl.MediaLibrarySettingsViewModel
import com.zxhhyj.music.domain.library.MediaLibrarySourceRow
import com.zxhhyj.music.ui.screen.settings.SettingsRowSection
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppSwitch
import com.zxhhyj.ui.basic.AppSwitchStyle
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSwitcher
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 媒体库设置：来源管理、本地导入与重扫，以及库级选项。
 * The screen uses shared scan state and handles permission requests, dialogs, and command feedback.
 */
@Composable
fun MediaLibrarySettingsScreen(
    viewModel: MediaLibrarySettingsViewModel,
    sourceActions: List<MediaSourceAction> = emptyList(),
) {
    val localScan = sourceActions.firstOrNull { it.kind == MediaSourceActionKind.LocalScan }
    val addActions = sourceActions.filter { action ->
        action.kind != MediaSourceActionKind.LocalScan
    }
    val scope = rememberCoroutineScope()
    val sourcesState by viewModel.sourcesState.collectAsState(initial = UiState.Idle)
    val pageState by viewModel.pageState.collectAsState()
    val importingLocal by viewModel.importingLocal.collectAsState()
    val sources = (sourcesState as? UiState.Content)?.data.orEmpty()
    val localSource = sources.firstOrNull { it.source.id == LOCAL_MEDIA_SOURCE_ID }
    val hasEnabledLocal = localScan != null && localSource?.source?.enabled == true
    val canRequestLocalRefresh = localScan != null && localSource != null &&
        localSource.source.enabled && !localSource.isSyncing && !importingLocal
    val canRequestRefreshAll = !importingLocal && sources.any { row ->
        row.source.enabled && !row.isSyncing && (row.source.id != LOCAL_MEDIA_SOURCE_ID || localScan != null)
    }
    if (importingLocal) BlockPageNavigationWhileActive()
    val mediaPermissionState = rememberMediaPermissionState()
    var showNavidromeDialog by rememberComponentState("show_navidrome_dialog") { false }
    var showAddSourceChooser by rememberComponentState("show_add_source_chooser") { false }
    var actionSourceId by remember { mutableStateOf<String?>(null) }
    var pendingUserRefresh by rememberComponentState("pending_user_refresh") { false }
    var pendingLocalSingleScan by rememberComponentState("pending_local_single_scan") { false }
    var editingSource by remember { mutableStateOf<MediaSource?>(null) }
    var deletingSource by remember { mutableStateOf<MediaSource?>(null) }

    fun requestRefreshAll() {
        if (!canRequestRefreshAll) return
        if (hasEnabledLocal && !mediaPermissionState.granted) {
            pendingUserRefresh = true
            pendingLocalSingleScan = false
            mediaPermissionState.request()
        } else {
            pendingUserRefresh = false
            viewModel.requestLocalRefresh()
        }
    }

    fun requestLocalSingleScan() {
        if (!canRequestLocalRefresh) return
        if (mediaPermissionState.granted) {
            pendingLocalSingleScan = false
            scope.launch { postScanFeedback(viewModel.scanSource(LOCAL_MEDIA_SOURCE_ID, fullRescan = true)) }
        } else {
            pendingLocalSingleScan = true
            pendingUserRefresh = false
            mediaPermissionState.request()
        }
    }

    // 只在明确的待刷新状态下续做，页面访问或界面重建时不做。    // Resume only an explicit pending refresh, never a page visit or an unrelated permission grant.
    LaunchedEffect(localScan != null, pendingUserRefresh, pendingLocalSingleScan, mediaPermissionState.granted) {
        if (pendingUserRefresh && (!hasEnabledLocal || mediaPermissionState.granted)) {
            pendingUserRefresh = false
            if (canRequestRefreshAll) {
                viewModel.requestLocalRefresh()
            }
        } else if (pendingLocalSingleScan && (localScan == null || mediaPermissionState.granted)) {
            pendingLocalSingleScan = false
            if (canRequestLocalRefresh) {
                postScanFeedback(viewModel.scanSource(LOCAL_MEDIA_SOURCE_ID, fullRescan = true))
            }
        }
    }

    val addOptions = addActions.map { action ->
        val title = stringResource(action.title)
        AddMediaSourceOption(
            title = title,
            subtitle = action.subtitle(),
            icon = action.icon,
            tint = when (action.kind) {
                MediaSourceActionKind.LocalFiles, MediaSourceActionKind.LocalDirectory -> Color(0xFF22A06B)
                MediaSourceActionKind.Navidrome -> NavidromeAccent
                MediaSourceActionKind.StarMusicCloud -> Color(0xFF7C5CFC)
                MediaSourceActionKind.LocalScan -> Color(0xFFE5484D)
            },
            onClick = {
                showAddSourceChooser = false
                when (action.kind) {
                    MediaSourceActionKind.LocalFiles, MediaSourceActionKind.LocalDirectory ->
                        launchLocalMediaImport(scope, checkNotNull(action.kind.pickerKind), title)
                    MediaSourceActionKind.Navidrome -> showNavidromeDialog = true
                    MediaSourceActionKind.StarMusicCloud -> viewModel.openAccount()
                    MediaSourceActionKind.LocalScan -> Unit
                }
            },
        )
    }

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(
                title = {
                    Text(
                        text = stringResource(Res.string.media_library_settings),
                        style = StarTheme.typography.navigationTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
        ) {
            if (addActions.isNotEmpty()) {
                item(key = "add_music") {
                    AddMusicCard(
                        modifier = Modifier
                            .padding(horizontal = adaptiveContentHorizontalPadding)
                            .padding(top = StarTheme.spacing.md),
                        onClick = { showAddSourceChooser = true },
                    )
                }
            }

            item(key = "sources") {
                SettingsRowSection(stringResource(Res.string.media_section_sources)) {
                    when (val state = sourcesState) {
                        UiState.Idle, UiState.Loading -> LoadingContent(
                            modifier = Modifier.fillMaxWidth().padding(vertical = StarTheme.spacing.lg),
                        )
                        is UiState.Error -> ErrorContent(
                            modifier = Modifier.fillMaxWidth().padding(vertical = StarTheme.spacing.lg),
                            message = when (state.kind) {
                                ErrorKind.Storage -> stringResource(Res.string.source_error_io)
                                ErrorKind.Unknown -> null
                            },
                        )
                        is UiState.Content -> {
                            if (state.data.isEmpty()) {
                                Text(
                                    text = stringResource(Res.string.nothing),
                                    modifier = Modifier.padding(StarTheme.spacing.lg),
                                    style = StarTheme.typography.caption,
                                    color = StarTheme.colors.onSurfaceVariant,
                                )
                            }
                            ColumnDividerList(state.data.size) { index ->
                                val row = state.data[index]
                                val source = row.source
                                MediaLibrarySourceItem(
                                    row = row,
                                    onShowActions = { actionSourceId = source.id },
                                    onOpen = { viewModel.openMediaSource(source.id) },
                                )
                            }
                        }
                    }
                    if (sources.isNotEmpty() || localScan != null) {
                        ItemDivider()
                        Item(
                            icon = {
                                Icon(
                                    imageVector = vectorResource(Res.drawable.ic_material_refresh),
                                    contentDescription = null,
                                    modifier = Modifier.size(StarTheme.sizes.iconDefault),
                                )
                            },
                            text = { Text(stringResource(Res.string.source_refresh_all)) },
                            subText = { Text(stringResource(Res.string.source_refresh_all_hint)) },
                            enabled = canRequestRefreshAll,
                            onClick = { requestRefreshAll() },
                        )
                    }
                }
            }

            item(key = "options") {
                SettingsRowSection(stringResource(Res.string.library_options)) {
                    ItemSwitcher(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_filter_alt),
                                contentDescription = null,
                                modifier = Modifier.size(StarTheme.sizes.iconDefault),
                            )
                        },
                        text = { Text(stringResource(Res.string.exclude_songs_under_one_minute)) },
                        subText = {},
                        checked = viewModel.excludeShortSongsEnabled,
                        enabled = !pageState.reloadingIndex,
                        onCheckedChange = { enabled ->
                            scope.launch { viewModel.setExcludeShortSongs(enabled) }
                        },
                    )
                }
            }

            item(key = "manage") {
                SettingsRowSection(stringResource(Res.string.media_section_manage)) {
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_hide_source),
                                contentDescription = null,
                                modifier = Modifier.size(StarTheme.sizes.iconDefault),
                            )
                        },
                        text = { Text(stringResource(Res.string.hidden_songs)) },
                        subText = {},
                    ) {
                        viewModel.openHiddenSongs()
                    }
                }
            }
        }
    }

    if (addActions.isNotEmpty()) {
        AddMediaSourceSheet(
            visible = showAddSourceChooser,
            options = addOptions,
            onDismiss = { showAddSourceChooser = false },
        )
    }
    // 选中的来源属于页面，列表项滚出视口时菜单也能保留并响应返回。
    sources.firstOrNull { it.source.id == actionSourceId }?.let { row ->
        val source = row.source
        val isLocal = source.id == LOCAL_MEDIA_SOURCE_ID
        val isCloud = source.providerType == MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD
        val isConfigurable = source.providerType == MediaLibraryController.PROVIDER_NAVIDROME
        SourceActionsDialog(
            sourceName = sourceDisplayName(source),
            sourceSubtitle = sourceProviderLabel(source),
            sourceIcon = providerIcon(source),
            sourceTint = providerTint(source),
            canSync = if (isLocal) canRequestLocalRefresh else source.enabled && !row.isSyncing,
            canEdit = isConfigurable || isCloud,
            canDelete = isConfigurable,
            editLabel = stringResource(
                if (isCloud) Res.string.source_action_manage_account else Res.string.source_action_edit,
            ),
            editIcon = if (isCloud) Res.drawable.ic_material_person else Res.drawable.ic_material_edit,
            enabled = source.enabled,
            onSync = {
                actionSourceId = null
                if (isLocal) requestLocalSingleScan()
                else scope.launch { postScanFeedback(viewModel.scanSource(source.id, fullRescan = true)) }
            },
            onEdit = {
                actionSourceId = null
                if (isCloud) viewModel.openAccount() else editingSource = source
            },
            onDelete = {
                actionSourceId = null
                deletingSource = source
            },
            onSetEnabled = { enabled ->
                actionSourceId = null
                scope.launch { runSourceChange { viewModel.setSourceEnabled(source.id, enabled) } }
            },
            onOpen = {
                actionSourceId = null
                viewModel.openMediaSource(source.id)
            },
            onDismiss = { actionSourceId = null },
        )
    }
    if (showNavidromeDialog && addActions.any { it.kind == MediaSourceActionKind.Navidrome }) {
        NavidromeSourceDialog(onDismiss = { showNavidromeDialog = false })
    }

    editingSource?.let { source ->
        when (source.providerType) {
            MediaLibraryController.PROVIDER_NAVIDROME -> NavidromeSourceDialog(
                source = source,
                onDismiss = { editingSource = null },
            )
        }
    }

    deletingSource?.let { source ->
        DeleteSourceDialog(
            sourceName = sourceDisplayName(source),
            onConfirm = {
                val removed = runSourceChange { viewModel.removeSource(source.id) }
                if (removed) ComposeToast.postToast(getString(Res.string.source_deleted))
                removed
            },
            onDismiss = { deletingSource = null },
        )
    }
}

private val MediaLibrarySourceRow.isSyncing: Boolean
    get() = state?.status == MediaLibraryController.STATUS_SYNCING

/** 渲染共用的来源状态与行级操作。/ Render shared source status and row-level actions. */
@Composable
private fun MediaLibrarySourceItem(
    row: MediaLibrarySourceRow,
    onShowActions: () -> Unit,
    onOpen: () -> Unit,
) {
    val source = row.source
    val displayName = sourceDisplayName(source)

    Item(
        icon = { SourceIconTile(icon = providerIcon(source), tint = providerTint(source)) },
        text = {
            Text(
                text = displayName,
                style = StarTheme.typography.labelStrong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        subText = {
            Text(
                text = lastSyncText(row.state) ?: sourceStatusText(source, row.state),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        actions = {
            Text(
                text = pluralStringResource(Res.plurals.song_count_short, row.songCount, row.songCount),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )
            AppIconButton(
                modifier = Modifier.size(StarTheme.sizes.action),
                onClick = onShowActions,
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_more_vert),
                    contentDescription = displayName,
                    modifier = Modifier.size(StarTheme.sizes.iconDefault),
                )
            }
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(StarTheme.sizes.iconDefault),
            )
        },
        onClick = onOpen,
    )

}

/** Navidrome 来源的强调色；与云曲库的紫区分开。 / Distinct from the cloud-library violet. */
private val NavidromeAccent = Color(0xFF0F8A7E)

/**
 * 顶部「添加音乐」入口：保留整块可点的卡片结构，只使用普通 surface 底色，不用浅红 tonal 背景。
 * The add-music entry keeps its full-width tappable card, but uses the normal surface color instead of a
 * light-red tonal background.
 */
@Composable
private fun AddMusicCard(modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppCard(
        backgroundColor = StarTheme.colors.surface,
        shape = StarTheme.shapes.button,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_add),
                contentDescription = null,
                modifier = Modifier.size(StarTheme.sizes.iconDefault),
                tint = StarTheme.colors.primary,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs)) {
                Text(
                    text = stringResource(Res.string.media_add_music),
                    style = StarTheme.typography.labelStrong,
                    color = StarTheme.colors.primary,
                )
                Text(
                    text = stringResource(Res.string.media_add_music_hint),
                    style = StarTheme.typography.caption,
                    color = StarTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(StarTheme.sizes.iconDefault),
                tint = StarTheme.colors.primary,
            )
        }
    }
}

/** 来源图标：按 provider 类型区分，列表里一眼能看出这是本地库还是在线来源。 */
internal fun providerIcon(source: MediaSource) = when (source.providerType) {
    "local" -> Res.drawable.ic_material_library_music
    MediaLibraryController.PROVIDER_NAVIDROME -> Res.drawable.ic_material_source
    "star-music-cloud" -> Res.drawable.ic_material_cloud_download
    else -> Res.drawable.ic_material_source
}

internal fun providerTint(source: MediaSource): Color = when (source.providerType) {
    "local" -> Color(0xFFE5484D)
    MediaLibraryController.PROVIDER_NAVIDROME -> NavidromeAccent
    "star-music-cloud" -> Color(0xFF7C5CFC)
    else -> Color(0xFF22A06B)
}

/** 「12 小时前」这类相对时间；从未同步过返回 null，由调用方回退到状态文案。 */
@Composable
@OptIn(ExperimentalTime::class)
private fun lastSyncText(state: MediaSourceState?): String? {
    val at = state?.lastSyncAtEpochMs ?: 0L
    if (at <= 0L) return null
    val minutes = ((Clock.System.now().toEpochMilliseconds() - at) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> stringResource(Res.string.time_just_now)
        minutes < 60 -> stringResource(Res.string.time_minutes_ago, minutes.toInt())
        minutes < 60 * 24 -> stringResource(Res.string.time_hours_ago, (minutes / 60).toInt())
        else -> stringResource(Res.string.time_days_ago, (minutes / (60 * 24)).toInt())
    }
}

/** 同一张卡片内各行之间的分隔线。/ Dividers between rows inside one card. */
@Composable
private fun ColumnDividerList(
    count: Int,
    item: @Composable (Int) -> Unit,
) {
    for (index in 0 until count) {
        item(index)
        if (index != count - 1) ItemDivider()
    }
}
