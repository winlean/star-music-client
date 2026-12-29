package com.zxhhyj.sae.platform

/** 一条可访问的本地音频条目；[sizeBytes]/[modifiedAtMs] 来自平台 stat。 */
data class LocalUriEntry(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedAtMs: Long,
)

/**
 * 平台侧的 URI 访问端口：持久化/激活授权、展开文件夹、按需打开成可读路径。
 * 鸿蒙的授权只覆盖 URI，标签库与解码器又只接受路径，因此打开动作必须由平台侧完成。
 * Platform port for authorized file URIs: persist/activate grants, expand folders, and open a URI
 * into a readable path. HarmonyOS grants cover the URI only, so the platform must do the opening.
 */
interface LocalUriAccess {
    /** 持久化读授权；false 表示授权没能保存（重启后需要重新选择）。 */
    suspend fun persist(uris: List<String>): Boolean

    /** 在本次进程里重新激活已持久化的授权；返回已失效的 URI。 */
    suspend fun activate(uris: List<String>): List<String>

    /** 展开成音频条目（文件夹递归），返回条目与无法读取的 URI。 */
    suspend fun expand(uris: List<String>): LocalUriExpansion

    /** 把 URI 打开成可读路径；null 表示当前不可用。 */
    suspend fun openPath(uri: String): String?

    /** 依次交付一批路径及其在 uris 中的偏移。路径只在 read 内有效，打开失败保留 null 占位。 */
    suspend fun withOpenPaths(uris: List<String>, read: suspend (Int, List<String?>) -> Unit)
}

/** [failed] 让调用方区分「目录确实是空的」和「授权失效/读不到」。 */
data class LocalUriExpansion(
    val entries: List<LocalUriEntry> = emptyList(),
    val failed: List<String> = emptyList(),
)
