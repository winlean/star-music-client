package com.zxhhyj.music.domain.model.song

import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID

/**
 * 歌曲存储键：`sourceId|itemKey`。
 *
 * 播放列表、隐藏歌曲、播放统计统一用这个键定位歌曲；`SongBean.data` 只是来源内部的 itemKey，
 * 多来源同路径时必须带上 sourceId 才能唯一。
 * Storage key for songs: `sourceId|itemKey`. Playlists, hidden songs and playback stats all use this
 * key; `SongBean.data` is only the item key inside a source, so multi-source libraries need the source id
 * to stay unambiguous.
 */
private const val SEPARATOR = '|'

fun SongBean.storageKey(): String = encodeSongKey(sourceId, data)

fun encodeSongKey(sourceId: String?, data: String): String =
    "${sourceId ?: LOCAL_MEDIA_SOURCE_ID}$SEPARATOR$data"

/**
 * 解析存储键；没有分隔符时当作旧数据（只有 itemKey），按本地来源处理。
 * Decodes a storage key; legacy values without a separator are treated as local item keys.
 */
fun decodeSongKey(key: String): Pair<String, String> {
    val separatorIndex = key.indexOf(SEPARATOR)
    return if (separatorIndex <= 0) {
        LOCAL_MEDIA_SOURCE_ID to key
    } else {
        key.substring(0, separatorIndex) to key.substring(separatorIndex + 1)
    }
}
