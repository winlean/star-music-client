package com.zxhhyj.sae.data.media.provider

import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult

/** 分页浏览结果。 / One page of provider entries. */
data class MediaPage(
    val items: List<MediaItem>,
    val nextCursor: String? = null,
)

/**
 * 媒体源 Provider SPI。
 *
 * 本地、Navidrome、云曲库等实现同一套契约；核心引擎不感知具体云盘 API。
 * Common provider SPI shared by local, Navidrome and cloud-library adapters.
 */
interface MediaSourceProvider {
    val type: String
    val displayName: String
    val capabilities: Set<MediaCapability>

    suspend fun test(source: MediaSource): ProviderResult<Unit>

    suspend fun browse(
        source: MediaSource,
        parentKey: String?,
        cursor: String?,
    ): ProviderResult<MediaPage>

    /**
     * 支持增量扫描的来源可覆写此方法，按 [previousItems]（key = `itemKey`）复用未变更条目；
     * 默认直接委托给 [browse]。
     */
    suspend fun browse(
        source: MediaSource,
        parentKey: String?,
        cursor: String?,
        previousItems: Map<String, MediaItem>,
        fullRescan: Boolean,
    ): ProviderResult<MediaPage> = browse(source, parentKey, cursor)

    suspend fun resolvePlayback(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<PlaybackSource>

    suspend fun readText(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<String?> = ProviderResult.Failure(
        ProviderError(ProviderErrorCode.UNSUPPORTED, "readText is not supported")
    )

    suspend fun delete(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<Unit> = ProviderResult.Failure(
        ProviderError(ProviderErrorCode.UNSUPPORTED, "delete is not supported")
    )

    /**
     * 服务端搜索；只实现 [MediaCapability.SEARCH] 的源需要覆写。
     * 已索引的内容走本地索引搜索，这个入口用于补齐尚未索引的条目。
     * Server-side search; only providers declaring [MediaCapability.SEARCH] override it. Indexed
     * content is already searchable locally, so this complements rather than replaces that.
     */
    suspend fun search(
        source: MediaSource,
        query: String,
        cursor: String? = null,
    ): ProviderResult<MediaPage> = ProviderResult.Failure(
        ProviderError(ProviderErrorCode.UNSUPPORTED, "search is not supported")
    )

    /** 歌词原文（LRC 或纯文本）；只实现 [MediaCapability.LYRICS] 的源需要覆写。 / Raw lyrics text. */
    suspend fun lyrics(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<String?> = ProviderResult.Failure(
        ProviderError(ProviderErrorCode.UNSUPPORTED, "lyrics are not supported")
    )
}

/** Provider 工厂。 / Factory for one provider type. */
interface MediaSourceProviderFactory {
    val type: String
    val displayName: String

    /**
     * 运行装配与 UI 共用的来源声明；type 必须与本工厂一致（registry 安装时校验）。
     * Source declaration shared by runtime and UI assembly; its type must match this factory.
     */
    val descriptor: MediaSourceDescriptor

    fun create(): MediaSourceProvider
}

/** 声明式来源动作；UI 从它生成 Add-Source 入口，不再依赖平台布尔开关。 / Declarative source action. */
enum class SourceActionKind {
    SCAN,
    IMPORT_FILES,
    IMPORT_DIRECTORY,
    CONFIGURE,
}

/** 本地媒体库的真实能力；只声明文件库的 store 不得声明 SYSTEM_LIBRARY。 / Real local-store capabilities. */
enum class LocalStoreCapability {
    SYSTEM_LIBRARY,      // OS media catalog (e.g. Android MediaStore)
    NATIVE_FILE_LIBRARY, // native directories and user import roots
    SCAN,
    IMPORT_FILES,
    IMPORT_DIRECTORY,
    READ_TEXT,
    DELETE,
    PLAYBACK_URI,
}

/** 一个可由平台执行的来源动作；[formId] 由 app/UI 映射到具体表单，kernel 不认识具体远端协议。 */
data class SourceActionDescriptor(
    val id: String,
    val kind: SourceActionKind,
    val formId: String? = null,
)

/** 来源描述符：provider、运行装配与 UI 共用同一份声明。 / Source descriptor shared by provider, runtime and UI. */
data class MediaSourceDescriptor(
    val type: String,
    val displayName: String,
    val capabilities: Set<MediaCapability>,
    val actions: List<SourceActionDescriptor> = emptyList(),
    val localCapabilities: Set<LocalStoreCapability> = emptySet(),
)

/** 索引工厂并拒绝重复类型，不创建 provider。 / Indexes factories and rejects duplicate types without creating providers. */
internal fun indexMediaSourceFactories(factories: List<MediaSourceProviderFactory>): Map<String, MediaSourceProviderFactory> =
    buildMap {
        for (factory in factories) {
            val type = factory.type
            require(type !in this) { "Duplicate media source provider type: $type" }
            require(factory.descriptor.type == type) {
                "Descriptor type ${factory.descriptor.type} does not match factory type $type"
            }
            put(type, factory)
        }
    }

/** Provider 注册表：通过完整工厂校验后才创建实现。 / Provider registry: creates implementations only after all factories are validated. */
class MediaSourceProviderRegistry(
    factories: List<MediaSourceProviderFactory>,
) {
    private val providers: Map<String, MediaSourceProvider> =
        indexMediaSourceFactories(factories).mapValues { (type, factory) ->
            val provider = factory.create()
            require(provider.type == type) {
                "Provider type ${provider.type} does not match registered type $type"
            }
            require(provider.capabilities == factory.descriptor.capabilities) {
                "Provider capabilities for $type do not match its descriptor"
            }
            provider
        }

    fun provider(type: String): MediaSourceProvider? = providers[type]

    fun availableTypes(): Set<String> = providers.keys
}

internal inline fun <T, R> ProviderResult<T>.map(transform: (T) -> R): ProviderResult<R> =
    when (this) {
        is ProviderResult.Success -> ProviderResult.Success(transform(value))
        is ProviderResult.Failure -> this
    }
