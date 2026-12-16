package com.zxhhyj.sae.data.media.metadata

import com.zxhhyj.taglib.TagLib
import com.zxhhyj.taglib.TagLibBackendUnavailableException
import com.zxhhyj.taglib.TagLibInput
import com.zxhhyj.taglib.TagLibMetadata
import com.zxhhyj.taglib.TagLibPatch
import com.zxhhyj.taglib.TagLibWriteResult

object TagLibMetadataAdapter : MetadataReader, MetadataWriter {
    override val available: Boolean get() = TagLib.available
    override val writeAvailable: Boolean get() = TagLib.writeAvailable

    override suspend fun read(input: MetadataInput): EmbeddedMetadata? = try {
        TagLib.read(input.toTagLibInput())?.toEmbeddedMetadata()
    } catch (error: TagLibBackendUnavailableException) {
        throw MetadataBackendUnavailableException(error.message.orEmpty(), error)
    }

    override suspend fun write(input: MetadataInput, patch: MetadataPatch): MetadataWriteResult = try {
        TagLib.write(input.toTagLibInput(), patch.toTagLibPatch()).toMetadataWriteResult()
    } catch (error: TagLibBackendUnavailableException) {
        throw MetadataBackendUnavailableException(error.message.orEmpty(), error)
    }
}

internal fun MetadataInput.toTagLibInput() = TagLibInput(fileName = fileName, bytes = bytes, path = path)

internal fun MetadataPatch.toTagLibPatch() = TagLibPatch(
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    lyrics = lyrics,
    coverBytes = coverBytes,
    coverMimeType = coverMimeType,
)

internal fun TagLibMetadata.toEmbeddedMetadata() = EmbeddedMetadata(
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    lyrics = lyrics,
    encoder = encoder,
    durationMs = durationMs,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    channels = channels,
    bitDepth = bitDepth,
    coverBytes = coverBytes,
    coverMimeType = coverMimeType,
)

internal fun TagLibWriteResult.toMetadataWriteResult(): MetadataWriteResult = when (this) {
    is TagLibWriteResult.Success -> MetadataWriteResult.Success(metadata.toEmbeddedMetadata(), bytes)
    is TagLibWriteResult.UnsupportedFormat -> MetadataWriteResult.UnsupportedFormat(reason)
    TagLibWriteResult.Unavailable -> MetadataWriteResult.Unavailable
    is TagLibWriteResult.Failure -> MetadataWriteResult.Failure(message)
}
