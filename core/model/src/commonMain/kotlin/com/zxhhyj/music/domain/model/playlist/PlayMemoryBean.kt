package com.zxhhyj.music.domain.model.playlist

import com.zxhhyj.sae.domain.model.media.MediaItemRef
import kotlinx.serialization.Serializable

/** 播放记忆。index 是所存队列中的位置，同一条目可出现多次。 */
@Serializable
data class PlayMemoryBean(
    val index: Int? = null,
    val songRefs: List<MediaItemRef>? = null,
)
