package com.zxhhyj.sae.platform

import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.song.SongBean

/**
 * SAE 本地媒体访问适配器：文件发现/已授权文件库、TagLib 元数据及文件操作。
 * [localStoreCapabilities] 描述真实可用的能力；浏览依赖 store 声明的扫描或文件库能力。
 * 旧 SongBean 与文件操作形状用于保留现有应用和索引的兼容性。
 * Local media access adapter. Capabilities describe actual discovery, authorized-file storage,
 * metadata and filesystem operations, not a compulsory system library on every platform.
 */
interface MediaLibrary {
    val localStoreCapabilities: Set<LocalStoreCapability>
        get() = setOf(LocalStoreCapability.PLAYBACK_URI)

    /** 完整读取来源范围；文件库来源只枚举已保存文件。失败不能伪装成空库。 */
    suspend fun scanSongs(): List<SongBean> =
        throw UnsupportedOperationException("Media discovery is not supported by this store")

    /**
     * 按 [previousItems]（key = `data`）增量扫描来源；[fullRescan] 为 true 时跳过复用并全量重读。
     * 默认直接回退至全量 [scanSongs]。
     */
    suspend fun scanSongs(previousItems: Map<String, SongBean>, fullRescan: Boolean): List<SongBean> =
        scanSongs()

    /** 仅枚举本次选择的路径，不读取旧根。 */
    suspend fun readImportSongs(paths: List<String>): List<SongBean> =
        throw UnsupportedOperationException("Local path import is not supported by this store")

    /** 增量保存用户扫描根；返回可撤销此次新增根的票据。 */
    suspend fun addImportPaths(paths: List<String>): MediaImportRollback =
        throw UnsupportedOperationException("Importing local paths is not supported by this store")

    /** Ordinary metadata read failures return null; cancellation and unavailable backends propagate. */
    suspend fun readSong(path: String, id: Long?): SongBean?

    // 兼容应用已有的文件编辑 API；来源 provider 会先按真实能力拒绝不支持的操作。
    fun readTextFile(path: String): String?
    fun writeFile(path: String, bytes: ByteArray): Boolean
    fun deleteFile(path: String): Boolean
    fun exists(path: String): Boolean
    fun fileSize(path: String): Long
    fun lastModified(path: String): Long
    fun parentPath(path: String): String?
    fun fileNameWithoutExtension(path: String): String

    /** 稳定条目 key → 播放 URI。 */
    suspend fun resolvePlaybackUri(path: String): String? = path
}
