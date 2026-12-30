package com.zxhhyj.music.ui.screen.medialib

import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.platform.MediaFilePickerKind
import com.zxhhyj.music.platform.mediaFilePicker
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.local_import_done
import com.zxhhyj.music.resources.local_import_failed
import com.zxhhyj.music.ui.dialog.SourceOptionRows
import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.music.ui.component.MusicToast
import com.zxhhyj.ui.basic.RoundColumn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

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

internal fun MediaSourceAction.supportedByPicker(): Boolean =
    kind.pickerKind?.let { it in localMediaImportController.supportedKinds } ?: true

@Composable
internal fun LocalMediaImportCard(
    scope: CoroutineScope,
    actions: List<MediaSourceAction>,
    enabled: Boolean,
) {
    RoundColumn {
        SourceOptionRows(actions, enabled) { action, title ->
            launchLocalMediaImport(scope, checkNotNull(action.kind.pickerKind), title)
        }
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
        LocalMediaImportResult.Imported -> MusicToast.success(getString(Res.string.local_import_done))
        is LocalMediaImportResult.Failure -> MusicToast.failure(getString(Res.string.local_import_failed, result.message))
        LocalMediaImportResult.Cancelled, LocalMediaImportResult.Busy -> Unit
    }
}
