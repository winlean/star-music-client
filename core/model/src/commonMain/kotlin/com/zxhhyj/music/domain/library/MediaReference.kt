package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.song.SongBean

/** 歌单里一条引用：可播放或不可播放。 / One playlist reference: playable or unavailable. */
sealed interface MediaReference {
    val key: String

    data class Available(override val key: String, val song: SongBean) : MediaReference

    data class Unavailable(override val key: String, val reason: UnavailableReason) : MediaReference
}

/** 引用不可播放的原因。 / Why a reference cannot be played. */
enum class UnavailableReason {
    SourceDisabled,
    SourceMissing,
    ItemMissing,
}
