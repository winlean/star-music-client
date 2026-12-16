package com.zxhhyj.sae.data.media.metadata

data class MetadataInput(
    val fileName: String,
    val bytes: ByteArray? = null,
    val path: String? = null,
)

data class EmbeddedMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val lyrics: String? = null,
    val encoder: String? = null,
    val durationMs: Long? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val channels: Int? = null,
    val bitDepth: Int? = null,
    val coverBytes: ByteArray? = null,
    val coverMimeType: String? = null,
)

/** Null keeps a field; an empty string clears it. Non-null artwork replaces the embedded cover. */
data class MetadataPatch(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val lyrics: String? = null,
    val coverBytes: ByteArray? = null,
    val coverMimeType: String? = null,
)

sealed interface MetadataWriteResult {
    data class Success(val metadata: EmbeddedMetadata, val bytes: ByteArray? = null) : MetadataWriteResult
    data class UnsupportedFormat(val reason: String? = null) : MetadataWriteResult
    data object Unavailable : MetadataWriteResult
    data class Failure(val message: String) : MetadataWriteResult
}

interface MetadataReader {
    val available: Boolean
    suspend fun read(input: MetadataInput): EmbeddedMetadata?
}

interface MetadataWriter {
    val writeAvailable: Boolean
    suspend fun write(input: MetadataInput, patch: MetadataPatch): MetadataWriteResult
}

class MetadataBackendUnavailableException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)
