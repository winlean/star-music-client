package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import com.zxhhyj.music.platform.MediaFilePickerKind
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** 添加来源的交互方式；本地扫描是独立操作，不等同于文件选择适配器。/ Source actions distinguish scanning from the file-picker adapter. */
enum class MediaSourceActionKind(val pickerKind: MediaFilePickerKind? = null) {
    LocalScan,
    LocalFiles(MediaFilePickerKind.Files),
    LocalDirectory(MediaFilePickerKind.Directory),
    Navidrome,
    StarMusicCloud,
}

/** 平台清单提供的媒体源操作；页面持有权限、选择器和表单状态。/ A manifest-provided source action; the page owns permissions, picker callbacks, and form state. */
class MediaSourceAction(
    val id: String,
    val kind: MediaSourceActionKind,
    val providerType: String,
    val title: StringResource,
    val icon: DrawableResource,
    val subtitle: @Composable () -> String,
)
