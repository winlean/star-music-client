package com.zxhhyj.music.domain.model.media

import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.embeddedLyricsOrNull
import com.zxhhyj.sae.domain.model.media.withEmbeddedLyrics

// 应用展示适配与刷新元数据合并策略。来源的 SongBean → MediaItem 归一化已归入 SAE source。
// App display adaptation and refresh policy; source normalization lives in SAE source.

/** 从统一媒体条目恢复当前 UI 使用的歌曲模型。 / Convert MediaItem to SongBean. */
fun MediaItem.toSongBean(): SongBean = SongBean(
    coverUrl = artworkKey,
    albumName = audio?.album,
    artistName = audio?.artist,
    duration = audio?.durationMs?.div(1000L),
    data = ref.itemKey,
    dateModified = modifiedAtEpochMs,
    songName = audio?.title ?: name,
    size = sizeBytes,
    id = null,
    bitrate = audio?.bitrateKbps,
    samplingRate = audio?.sampleRateHz,
    lyric = extraJson.embeddedLyricsOrNull(),
    channels = audio?.channels ?: 0,
    encoder = null,
    genre = audio?.genre,
    bitDepth = audio?.bitDepth,
    sourceId = ref.sourceId,
    mimeType = mimeType,
)

/**
 * 刷新时保留本地已回填的元数据。
 *
 * 文件型来源每次刷新都只能给出文件名；如果直接替换快照，缓存后回填的标题、封面和歌词会被抹掉。
 * 这里让 provider 的新值优先，缺失字段沿用索引里的旧值。
 * Preserve locally backfilled metadata across refresh. File-based sources can only report file names
 * on every refresh, so replacing the snapshot would drop tags read after caching. Provider values win
 * and missing fields fall back to the indexed item.
 */
fun MediaItem.preserveLocalMetadata(previous: MediaItem?): MediaItem {
    if (previous == null) return this
    // 旧版本把文件名写进 title，等于 name 的标题是占位值，不能跨刷新带下去。
    // Older versions wrote the file name into title; a title equal to name is a placeholder and must not survive a refresh.
    val previousAudio = previous.audio?.takeUnless { it.title == previous.name }
    // 取到局部变量：跨模块对属性的智能转换不成立。
    // Local copy: cross-module smart casts on properties do not hold.
    val currentAudio = audio
    val mergedAudio = when {
        currentAudio == null -> previousAudio
        previousAudio == null -> currentAudio
        else -> currentAudio.copy(
            title = currentAudio.title ?: previousAudio.title,
            artist = currentAudio.artist ?: previousAudio.artist,
            album = currentAudio.album ?: previousAudio.album,
            genre = currentAudio.genre ?: previousAudio.genre,
            durationMs = currentAudio.durationMs ?: previousAudio.durationMs,
            bitrateKbps = currentAudio.bitrateKbps ?: previousAudio.bitrateKbps,
            sampleRateHz = currentAudio.sampleRateHz ?: previousAudio.sampleRateHz,
            channels = currentAudio.channels ?: previousAudio.channels,
            bitDepth = currentAudio.bitDepth ?: previousAudio.bitDepth,
        )
    }
    val previousLyrics = previous.extraJson.embeddedLyricsOrNull()
    val mergedExtras = when {
        extraJson.embeddedLyricsOrNull() != null -> extraJson
        previousLyrics != null -> extraJson.withEmbeddedLyrics(previousLyrics)
        else -> extraJson
    }
    return copy(
        audio = mergedAudio,
        artworkKey = artworkKey ?: previous.artworkKey,
        extraJson = mergedExtras,
    )
}
