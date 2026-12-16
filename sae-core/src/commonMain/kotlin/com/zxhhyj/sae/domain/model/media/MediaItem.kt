package com.zxhhyj.sae.domain.model.media

import kotlinx.serialization.Serializable

/** 媒体条目类型。 / Kind of a media entry. */
@Serializable
enum class MediaItemKind {
    AUDIO,
    FOLDER,
    OTHER,
}

/** 跨源媒体条目引用。 / Globally unique media item reference. */
@Serializable
data class MediaItemRef(
    val sourceId: String,
    val itemKey: String,
)

/** 音频元数据。 / Audio metadata. */
@Serializable
data class AudioMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val durationMs: Long? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val bitDepth: Int? = null,
)

/**
 * 媒体引擎统一条目模型。
 * Unified media item model used by providers, the index and the engine.
 */
@Serializable
data class MediaItem(
    val ref: MediaItemRef,
    val parentKey: String? = null,
    val name: String,
    val kind: MediaItemKind = MediaItemKind.AUDIO,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val modifiedAtEpochMs: Long = 0L,
    val etag: String? = null,
    val audio: AudioMetadata? = null,
    val artworkKey: String? = null,
    val lyricKey: String? = null,
    val extraJson: String? = null,
)
