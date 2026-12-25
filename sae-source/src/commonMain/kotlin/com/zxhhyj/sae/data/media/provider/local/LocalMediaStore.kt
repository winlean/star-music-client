package com.zxhhyj.sae.data.media.provider.local

import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.platform.MediaImportRollback

/**
 * Local-source port, independent of the application. Operations are optional and describe an actual
 * store: native discovery or known-path playback. Unsupported operations fail explicitly; an empty
 * snapshot and cancellation have their own distinct meanings.
 */
interface LocalMediaStore {
    val capabilities: Set<LocalStoreCapability>

    /** Full discovery or enumeration of saved files; never opens a picker. */
    suspend fun scan(): List<MediaItem> =
        throw UnsupportedOperationException("Media discovery is not supported by this store")

    /** Incremental discovery reusing unchanged entries from [previousItems] unless [fullRescan] is true. */
    suspend fun scan(previousItems: Map<String, MediaItem>, fullRescan: Boolean): List<MediaItem> =
        scan()

    suspend fun read(itemKey: String): MediaItem?

    suspend fun importFiles(paths: List<String>): List<MediaItem> =
        throw UnsupportedOperationException("File import is not supported by this store")

    /** Persist roots and return the rollback ticket; ownership of the ticket belongs to the caller. */
    suspend fun addDirectoryRoots(paths: List<String>): MediaImportRollback =
        throw UnsupportedOperationException("Directory import is not supported by this store")

    fun parentKey(itemKey: String): String?
    suspend fun resolvePlaybackUri(itemKey: String): String?

    fun readText(itemKey: String): String? =
        throw UnsupportedOperationException("READ_TEXT is not supported by this local store")

    fun delete(itemKey: String): Boolean =
        throw UnsupportedOperationException("DELETE is not supported by this local store")
}
