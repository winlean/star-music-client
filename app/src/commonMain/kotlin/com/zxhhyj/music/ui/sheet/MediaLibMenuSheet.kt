package com.zxhhyj.music.ui.sheet

import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.domain.settings.SongSortEnum
import com.zxhhyj.music.domain.library.MediaLibraryController

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.ScanRejection
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.music.platform.rememberMediaPermissionState
import com.zxhhyj.music.resources.ic_material_source
import com.zxhhyj.music.resources.media_library_settings
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.ui.screen.medialib.localLibraryNameResource
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.music.ui.screen.medialib.localMediaImportBusy
import com.zxhhyj.music.ui.screen.medialib.scanFailureText
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSubTitle
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlinx.coroutines.launch
import com.zxhhyj.music.resources.ascending
import com.zxhhyj.music.resources.date_modified
import com.zxhhyj.music.resources.descending
import com.zxhhyj.music.resources.ic_material_abc
import com.zxhhyj.music.resources.ic_material_access_time
import com.zxhhyj.music.resources.ic_material_arrow_downward
import com.zxhhyj.music.resources.ic_material_arrow_upward
import com.zxhhyj.music.resources.ic_material_person
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_timer
import com.zxhhyj.music.resources.shortcut_add
import com.zxhhyj.music.resources.singer_name
import com.zxhhyj.music.resources.song_duration
import com.zxhhyj.music.resources.song_name
import com.zxhhyj.music.resources.sort_by
import com.zxhhyj.music.resources.source_refresh_all
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

private val SongSortEnum.itemName: String
    @Composable get() = when (this) {
        SongSortEnum.SONG_NAME -> stringResource(Res.string.song_name)
        SongSortEnum.SONG_DURATION -> stringResource(Res.string.song_duration)
        SongSortEnum.SINGER_NAME -> stringResource(Res.string.singer_name)
        SongSortEnum.DATE_MODIFIED -> stringResource(Res.string.date_modified)
    }

private val SongSortEnum.itemIcon: ImageVector
    // 图标在组合期读取，因为 vectorResource 需要组合上下文。 / Resolve icons during composition because vectorResource requires it.
    @Composable get() = when (this) {
        SongSortEnum.SONG_NAME -> vectorResource(Res.drawable.ic_material_abc)
        SongSortEnum.SONG_DURATION -> vectorResource(Res.drawable.ic_material_timer)
        SongSortEnum.SINGER_NAME -> vectorResource(Res.drawable.ic_material_person)
        SongSortEnum.DATE_MODIFIED -> vectorResource(Res.drawable.ic_material_access_time)
    }

@Composable
fun MediaLibMenuSheet(
    mainNavigation: MainNavigator,
) {
    val actions = LocalOverlayActions.current
    val scope = rememberCoroutineScope()
    val mediaPermission = rememberMediaPermissionState()
    val importingLocal by localMediaImportBusy.collectAsState()
    val localSourceName = stringResource(localLibraryNameResource())
    var refreshing by rememberComponentState("refreshing") { false }
    var pendingRefresh by rememberComponentState("pendingRefresh") { false }
    fun requestBatchScan() {
        if (refreshing || importingLocal) return
        val localEnabled = MediaLibraryController.sources.value.any { it.id == LOCAL_MEDIA_SOURCE_ID && it.enabled }
        if (localEnabled && !mediaPermission.granted) {
            pendingRefresh = true
            mediaPermission.request()
            return
        }
        refreshing = true
        scope.launch {
            try {
                // 保留任务所属的 Sheet，完成后再关闭；拒权时不会触碰本地索引。
                // Keep the task's sheet alive until completion; denied permission never reaches the local index.
                val displayNames = MediaLibraryController.sources.value.associate { it.id to it.displayName }
                val report = MediaLibraryController.scanAll()
                val failures = report.results.mapNotNull { (sourceId, result) ->
                    if (result is ScanResult.Rejected && result.reason == ScanRejection.SOURCE_DISABLED) {
                        return@mapNotNull null
                    }
                    val failure = scanFailureText(result)?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val displayName = displayNames[sourceId]
                        ?: MediaLibraryController.sources.value.firstOrNull { it.id == sourceId }?.displayName
                    val sourceName = if (sourceId == LOCAL_MEDIA_SOURCE_ID && displayName == LocalMediaSource.displayName) {
                        localSourceName
                    } else {
                        displayName?.ifBlank { sourceId } ?: sourceId
                    }
                    "$sourceName: $failure"
                }
                if (failures.isNotEmpty()) {
                    ComposeToast.postToast(failures.joinToString("\n"))
                }
                actions.dismissSheet()
            } finally {
                refreshing = false
            }
        }
    }
    LaunchedEffect(pendingRefresh, mediaPermission.granted) {
        if (pendingRefresh && mediaPermission.granted) {
            pendingRefresh = false
            requestBatchScan()
        }
    }
    LazyColumn {
        item {
            ItemSubTitle {
                Text(text = stringResource(Res.string.shortcut_add))
            }
        }
        item {
            RoundColumn {
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_refresh),
                            contentDescription = null
                        )
                    },
                    text = { Text(stringResource(Res.string.source_refresh_all)) },
                    subText = { },
                    enabled = !refreshing && !importingLocal,
                    onClick = { requestBatchScan() },
                )
                ItemDivider()
                Item(
                    icon = { Icon(vectorResource(Res.drawable.ic_material_source), null) },
                    text = { Text(stringResource(Res.string.media_library_settings)) },
                    subText = {},
                    enabled = !refreshing,
                ) {
                    actions.dismissSheet()
                    mainNavigation.push(ScreenDestination.MediaLibrarySettings)
                }
            }
        }
        item {
            ItemSubTitle {
                Text(text = stringResource(Res.string.sort_by))
            }
        }
        item {
            RoundColumn {
                SongSortEnum.entries.forEachIndexed { index, type ->
                    ItemCheckbox(
                        icon = {
                            Icon(
                                imageVector = type.itemIcon,
                                contentDescription = type.itemName
                            )
                        },
                        text = { Text(text = type.itemName) },
                        subText = { },
                        checked = SettingsController.SongSort == type.ordinal,
                        onCheckedChange = {
                            SettingsController.SongSort = type.ordinal
                        }
                    )
                    if (index != SongSortEnum.entries.size - 1) {
                        ItemDivider()
                    }
                }
            }
        }
        item {
            ItemSpacer()
        }
        item {
            RoundColumn(modifier = Modifier.fillMaxWidth()) {
                ItemCheckbox(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_arrow_upward),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.ascending)) },
                    subText = { },
                    checked = !SettingsController.EnableDescending,
                    onCheckedChange = {
                        SettingsController.EnableDescending = false
                    }
                )
                ItemDivider()
                ItemCheckbox(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_arrow_downward),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.descending)) },
                    subText = { },
                    checked = SettingsController.EnableDescending,
                    onCheckedChange = {
                        SettingsController.EnableDescending = true
                    }
                )
            }
        }
    }
}
