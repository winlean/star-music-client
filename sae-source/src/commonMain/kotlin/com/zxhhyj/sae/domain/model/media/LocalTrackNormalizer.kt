package com.zxhhyj.sae.domain.model.media

import com.zxhhyj.sae.domain.model.song.SongBean

/** 兼容本地 TagLib 记录 → SAE 统一媒体条目。 / Normalize a legacy local track record. */
fun SongBean.toMediaItem(
    sourceId: String = this.sourceId ?: LOCAL_MEDIA_SOURCE_ID,
    parentKey: String? = null,
): MediaItem = MediaItem(
    ref = MediaItemRef(sourceId, data),
    parentKey = parentKey,
    name = songName,
    kind = MediaItemKind.AUDIO,
    sizeBytes = size,
    modifiedAtEpochMs = dateModified,
    audio = AudioMetadata(
        title = songName,
        artist = artistName,
        album = albumName,
        genre = genre,
        durationMs = duration?.times(1000L),
        bitrateKbps = bitrate,
        sampleRateHz = samplingRate,
        channels = channels,
        bitDepth = bitDepth,
    ),
    artworkKey = coverUrl,
    extraJson = lyric?.takeIf { it.isNotBlank() }?.let(::embeddedLyricsExtras),
)
