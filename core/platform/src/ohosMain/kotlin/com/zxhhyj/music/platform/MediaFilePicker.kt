package com.zxhhyj.music.platform

import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.local_import_no_audio
import com.zxhhyj.music.resources.local_import_picker_unavailable
import org.jetbrains.compose.resources.getString

/**
 * 鸿蒙选择器：调用 ArkTS 的系统文件选择器，返回原文件（或文件夹）URI，不复制任何内容。 * 文件夹模式返回文件夹 URI，导入阶段由平台侧递归展开。 * The HarmonyOS picker returns the picked file or folder URIs and copies nothing; folder URIs are
 * expanded by the platform during import.
 */
actual fun createMediaFilePicker(): MediaFilePicker = OhosMediaFilePicker()

private class OhosMediaFilePicker : MediaFilePicker {
    override val supportedKinds: Set<MediaFilePickerKind> =
        setOf(MediaFilePickerKind.Files, MediaFilePickerKind.Directory)

    override suspend fun pick(kind: MediaFilePickerKind, title: String): MediaFilePickerResult {
        val reply = OhosLocalMedia.pick(kind)
            ?: return MediaFilePickerResult.Failure(getString(Res.string.local_import_picker_unavailable))
        return when {
            OhosLocalMedia.isCancelled(reply) -> MediaFilePickerResult.Cancelled
            OhosLocalMedia.isSelected(reply) && reply.paths.isNotEmpty() -> MediaFilePickerResult.Selected(reply.paths)
            OhosLocalMedia.isSelected(reply) -> MediaFilePickerResult.Failure(getString(Res.string.local_import_no_audio))
            else -> MediaFilePickerResult.Failure(reply.message ?: "Unable to open the file picker")
        }
    }
}
