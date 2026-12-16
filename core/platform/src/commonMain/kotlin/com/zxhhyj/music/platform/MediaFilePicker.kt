package com.zxhhyj.music.platform

/** 媒体导入的选择模式，不向业务层暴露 FileKit 类型。/ Media import selection modes without exposing FileKit types to the app. */
enum class MediaFilePickerKind { Files, Directory }

/** 明确区分选中、取消和失败，取消不能清空媒体库。/ Distinguishes selection, cancellation, and failure so cancellation cannot empty the library. */
sealed interface MediaFilePickerResult {
    data class Selected(val paths: List<String>) : MediaFilePickerResult
    data object Cancelled : MediaFilePickerResult
    data class Failure(val message: String) : MediaFilePickerResult
}

/** 独立的文件选择适配边界，平台只声明实际支持的能力。/ Independent picker adapter boundary advertising only supported platform capabilities. */
interface MediaFilePicker {
    val supportedKinds: Set<MediaFilePickerKind>
    suspend fun pick(kind: MediaFilePickerKind, title: String): MediaFilePickerResult
}

expect fun createMediaFilePicker(): MediaFilePicker

val mediaFilePicker: MediaFilePicker by lazy { createMediaFilePicker() }

/** 未接入的目标保留现有扫描流程，不显示无效导入入口。/ Targets without this adapter retain their existing scanners and hide unsupported import actions. */
object UnsupportedMediaFilePicker : MediaFilePicker {
    override val supportedKinds: Set<MediaFilePickerKind> = emptySet()
    override suspend fun pick(kind: MediaFilePickerKind, title: String): MediaFilePickerResult =
        MediaFilePickerResult.Failure("Local file selection is not supported on this platform")
}
