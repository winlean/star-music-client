package com.zxhhyj.music.ui.selection

import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.song.SongBean

/** 列表内稳定选择键；不依赖列表下标。 / Stable selection key independent of list indices. */
fun SongBean.selectionKey(): String =
    "${sourceId ?: LOCAL_MEDIA_SOURCE_ID}\u0000$data"

/** 选择作用域常量；组件与 ViewModel 共用，避免字符串不一致。 / Selection scope constants shared by components and ViewModels. */
object MediaSelectionScope {

    const val MediaLibrary: String = "media_library"
}
