package com.zxhhyj.sae.data.media.provider.local

import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.MediaSourceProvider
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.SourceActionDescriptor
import com.zxhhyj.sae.data.media.provider.SourceActionKind
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.playback.PlaybackFormats

/**
 * 本地来源 Provider：通过 [LocalMediaStore] 端口读取平台本地库。
 * 能力来自 store 的实际声明（Android 的系统媒体库、鸿蒙的用户授权文件与已知路径）。
 * Local source provider over a [LocalMediaStore] port. Capabilities come from the store's real
 * declaration: Android MediaStore, and HarmonyOS picked-file roots plus known-path playback.
 */
class LocalMediaSourceProvider(
    private val store: LocalMediaStore,
) : MediaSourceProvider {

    override val type: String = TYPE

    override val displayName: String = "Local"

    override val capabilities: Set<MediaCapability> = store.capabilities.toMediaCapabilities()

    override suspend fun test(source: MediaSource): ProviderResult<Unit> = ProviderResult.Success(Unit)

    override suspend fun browse(
        source: MediaSource,
        parentKey: String?,
        cursor: String?,
    ): ProviderResult<MediaPage> = browse(source, parentKey, cursor, emptyMap(), fullRescan = true)

    override suspend fun browse(
        source: MediaSource,
        parentKey: String?,
        cursor: String?,
        previousItems: Map<String, MediaItem>,
        fullRescan: Boolean,
    ): ProviderResult<MediaPage> {
        if (MediaCapability.BROWSE !in capabilities) {
            return failure(ProviderErrorCode.UNSUPPORTED, "Browsing is not supported on this platform")
        }
        return try {
            val items = store.scan(previousItems, fullRescan)
                .map { item -> item.copy(ref = item.ref.copy(sourceId = source.id)) }
                .filter { item -> parentKey == null || item.parentKey == parentKey }
            ProviderResult.Success(MediaPage(items = items))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(ProviderErrorCode.IO, e.message ?: "Local media scan failed", e)
        }
    }

    override suspend fun resolvePlayback(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<PlaybackSource> {
        if (MediaCapability.PLAY !in capabilities) {
            return failure(ProviderErrorCode.UNSUPPORTED, "Playback is not supported by this local store")
        }
        if (!PlaybackFormats.supportsFileName(ref.itemKey)) {
            return failure(ProviderErrorCode.UNSUPPORTED, "Unsupported audio format")
        }
        val uri = store.resolvePlaybackUri(ref.itemKey)
            ?: return failure(ProviderErrorCode.LOCAL_FILE_UNAVAILABLE, "Local media is no longer available")
        // 本地来源不带 remote cache 的 sourceId/itemKey：避免触发云下载/回填状态。
        return ProviderResult.Success(
            PlaybackSource(
                uri = uri,
                cacheKey = "${source.id}:${ref.itemKey}",
                reopenUri = ref.itemKey,
            ),
        )
    }

    override suspend fun readText(source: MediaSource, ref: MediaItemRef): ProviderResult<String?> {
        if (MediaCapability.READ_TEXT !in capabilities) {
            return failure(ProviderErrorCode.UNSUPPORTED, "readText is not supported on this platform")
        }
        return try {
            ProviderResult.Success(store.readText(ref.itemKey))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(ProviderErrorCode.IO, e.message.orEmpty(), e)
        }
    }

    override suspend fun delete(source: MediaSource, ref: MediaItemRef): ProviderResult<Unit> {
        if (MediaCapability.DELETE !in capabilities) {
            return failure(ProviderErrorCode.UNSUPPORTED, "delete is not supported on this platform")
        }
        return try {
            if (store.delete(ref.itemKey)) ProviderResult.Success(Unit)
            else failure(ProviderErrorCode.IO, "Unable to delete ${ref.itemKey}")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(ProviderErrorCode.IO, e.message.orEmpty(), e)
        }
    }

    private fun failure(code: ProviderErrorCode, message: String, cause: Throwable? = null) =
        ProviderResult.Failure(ProviderError(code = code, message = message, cause = cause))

    companion object {
        const val TYPE: String = LOCAL_MEDIA_SOURCE_ID
    }
}

/** 工厂：把 store 的能力翻译成描述符（运行装配与 UI 共用）。 / Factory translating store capabilities into one descriptor. */
class LocalMediaSourceProviderFactory(
    capabilities: Set<LocalStoreCapability>,
    private val storeFactory: () -> LocalMediaStore,
) : MediaSourceProviderFactory {
    constructor(store: LocalMediaStore) : this(store.capabilities, { store })

    private val declared = capabilities.toSet()
    override val type: String = LocalMediaSourceProvider.TYPE
    override val displayName: String = "Local"
    override val descriptor: MediaSourceDescriptor = MediaSourceDescriptor(
        type = type,
        displayName = displayName,
        capabilities = declared.toMediaCapabilities(),
        actions = declared.toLocalActions(),
        localCapabilities = declared,
    )

    /** Reading a descriptor never opens a store; the same declared capabilities are checked on creation. */
    override fun create(): MediaSourceProvider {
        val store = storeFactory()
        require(store.capabilities == declared) { "Local store capabilities do not match its installed profile" }
        return LocalMediaSourceProvider(store)
    }
}

internal fun Set<LocalStoreCapability>.toMediaCapabilities(): Set<MediaCapability> = buildSet {
    if (LocalStoreCapability.SYSTEM_LIBRARY in this@toMediaCapabilities ||
        LocalStoreCapability.NATIVE_FILE_LIBRARY in this@toMediaCapabilities
    ) {
        add(MediaCapability.BROWSE)
    }
    if (LocalStoreCapability.PLAYBACK_URI in this@toMediaCapabilities) add(MediaCapability.PLAY)
    if (LocalStoreCapability.READ_TEXT in this@toMediaCapabilities) add(MediaCapability.READ_TEXT)
    if (LocalStoreCapability.DELETE in this@toMediaCapabilities) add(MediaCapability.DELETE)
}

internal fun Set<LocalStoreCapability>.toLocalActions(): List<SourceActionDescriptor> = buildList {
    if (LocalStoreCapability.SCAN in this@toLocalActions) {
        add(SourceActionDescriptor(id = "local.scan", kind = SourceActionKind.SCAN))
    }
    if (LocalStoreCapability.IMPORT_FILES in this@toLocalActions) {
        add(SourceActionDescriptor(id = "local.files", kind = SourceActionKind.IMPORT_FILES))
    }
    if (LocalStoreCapability.IMPORT_DIRECTORY in this@toLocalActions) {
        add(SourceActionDescriptor(id = "local.directory", kind = SourceActionKind.IMPORT_DIRECTORY))
    }
}
