package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.music.platform.MediaFilePickerKind
import com.zxhhyj.music.platform.mediaFilePicker
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_folder
import com.zxhhyj.music.resources.ic_material_insert_drive_file
import com.zxhhyj.music.resources.local_import_directory
import com.zxhhyj.music.resources.local_import_directory_hint
import com.zxhhyj.music.resources.local_import_done
import com.zxhhyj.music.resources.local_import_failed
import com.zxhhyj.music.resources.local_import_files
import com.zxhhyj.music.resources.local_import_files_hint
import com.zxhhyj.music.resources.local_import_working
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemDivider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private val localMediaImportController by lazy {
    LocalMediaImportController(
        picker = mediaFilePicker,
        savePaths = { mediaLibrary.addImportPaths(it) },
        commitSelection = { paths ->
            when (val result = MediaLibraryController.importLocalPaths(paths)) {
                is ScanResult.Committed -> ProviderResult.Success(Unit)
                else -> ProviderResult.Failure(ProviderError(
                    ProviderErrorCode.IO,
                    scanFailureText(result) ?: "The local source is already scanning",
                ))
            }
        },
    )
}

val localMediaImportBusy get() = localMediaImportController.busy

/** 设置页与本地来源详情共用导入入口；不在页面进入时选择或扫描。/ Shared explicit import actions for settings and local-source details; page entry never picks or scans. */
@Composable
fun LocalMediaImportCard(
    scope: CoroutineScope,
    enabled: Boolean = true,
    insideSection: Boolean = false,
) {
    val controller = localMediaImportController
    if (controller.supportedKinds.isEmpty()) return
    val busy by controller.busy.collectAsState()
    val fileTitle = stringResource(Res.string.local_import_files)
    val directoryTitle = stringResource(Res.string.local_import_directory)

    fun launchImport(kind: MediaFilePickerKind, title: String) {
        launchLocalMediaImport(scope, kind, title)
    }

    val content: @Composable () -> Unit = {
        if (MediaFilePickerKind.Files in controller.supportedKinds) {
            Item(
                icon = { Icon(vectorResource(Res.drawable.ic_material_insert_drive_file), null) },
                text = { Text(fileTitle) },
                subText = { Text(stringResource(if (busy) Res.string.local_import_working else Res.string.local_import_files_hint)) },
                enabled = enabled && !busy,
                onClick = { launchImport(MediaFilePickerKind.Files, fileTitle) },
            )
        }
        if (MediaFilePickerKind.Files in controller.supportedKinds && MediaFilePickerKind.Directory in controller.supportedKinds) {
            ItemDivider()
        }
        if (MediaFilePickerKind.Directory in controller.supportedKinds) {
            Item(
                icon = { Icon(vectorResource(Res.drawable.ic_material_folder), null) },
                text = { Text(directoryTitle) },
                subText = { Text(stringResource(Res.string.local_import_directory_hint)) },
                actions = {
                    if (busy) CircularProgressIndicator(
                        modifier = Modifier.size(StarTheme.sizes.icon),
                        strokeWidth = StarTheme.spacing.xxs,
                        color = StarTheme.colors.primary,
                    )
                },
                enabled = enabled && !busy,
                onClick = { launchImport(MediaFilePickerKind.Directory, directoryTitle) },
            )
        }
    }
    if (insideSection) {
        content()
    } else {
        RoundColumn { content() }
    }
}

/** 统一入口调用：导入结果提示与卡片内一致。/ Shared import action with the same result toasts as the card. */
fun launchLocalMediaImport(
    scope: CoroutineScope,
    kind: MediaFilePickerKind,
    title: String,
) {
    scope.launch { postImportFeedback(localMediaImportController.importMedia(kind, title)) }
}

private suspend fun postImportFeedback(result: LocalMediaImportResult) {
    when (result) {
        LocalMediaImportResult.Imported -> ComposeToast.postToast(getString(Res.string.local_import_done))
        is LocalMediaImportResult.Failure -> ComposeToast.postToast(getString(Res.string.local_import_failed, result.message))
        LocalMediaImportResult.Cancelled, LocalMediaImportResult.Busy -> Unit
    }
}
