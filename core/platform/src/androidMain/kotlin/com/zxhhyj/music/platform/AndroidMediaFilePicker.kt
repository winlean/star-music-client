package com.zxhhyj.music.platform

import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.local_import_picker_unavailable
import org.jetbrains.compose.resources.getString

actual fun createMediaFilePicker(): MediaFilePicker = AndroidMediaFilePicker()

private class AndroidMediaFilePicker : MediaFilePicker {
    override val supportedKinds: Set<MediaFilePickerKind> =
        setOf(MediaFilePickerKind.Files, MediaFilePickerKind.Directory)

    override suspend fun pick(kind: MediaFilePickerKind, title: String): MediaFilePickerResult {
        val result = when (kind) {
            MediaFilePickerKind.Files -> AndroidDocumentPicker.pickAudioFiles()
            MediaFilePickerKind.Directory -> AndroidDocumentPicker.pickDirectory()
        }
        return when (result) {
            is AndroidPathPickResult.Selected -> MediaFilePickerResult.Selected(result.uris.map { it.toString() })
            AndroidPathPickResult.Cancelled -> MediaFilePickerResult.Cancelled
            AndroidPathPickResult.Unsupported ->
                MediaFilePickerResult.Failure(getString(Res.string.local_import_picker_unavailable))
            AndroidPathPickResult.Busy ->
                MediaFilePickerResult.Failure("Another file picker request is already in progress")
        }
    }
}
