@file:OptIn(ExperimentalEncodingApi::class, ExperimentalForeignApi::class)

package com.zxhhyj.sae.platform

import com.zxhhyj.sae.data.media.metadata.MetadataBackendUnavailableException
import com.zxhhyj.sae.data.media.metadata.MetadataInput
import com.zxhhyj.sae.data.media.metadata.MetadataReader
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.util.StableHash
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import platform.posix.stat

/**
 * 鸿蒙本地媒体库：**引用**用户选中的原文件，不复制。
 *
 * 索引里存的是文件 URI；读标签或播放时由平台侧把 URI 打开成 `/proc/self/fd/<fd>`，标签库与解码器仍按路径工作。
 * 代价：外部歌词与删除不可用（文件不是我们的），扫描依赖已保存的根 URI 列表。
 * HarmonyOS local library that references picked files instead of copying them. The index stores URIs;
 * the platform opens them into `/proc/self/fd/<fd>` so TagLib and playback keep working on paths.
 * External lyrics and deletion are unavailable because these files are not ours.
 */
class LocalMediaLibrary(
    private val metadataReader: MetadataReader,
    private val access: LocalUriAccess,
    private val rootsFile: String,
    private val coverCacheDirectory: String = "",
) : MediaLibrary {

    override val localStoreCapabilities: Set<LocalStoreCapability> = LocalStoreProfiles.harmony

    private val grants = LocalUriGrantRestorer(access::activate, access::openPath)
    private val knownSizes = mutableMapOf<String, Long>()
    private val knownModified = mutableMapOf<String, Long>()
    private val coverTempLock = Mutex()
    private var coverTempSequence = 0L

    /**
     * 扫描已保存的根；单个根读不出来时跳过，但全部失败要报错 —— 空快照不能冒充空库。
     * Scans the saved roots, skipping unreadable ones; an all-failed scan is an error so an empty
     * snapshot never masks lost grants.
     */
    override suspend fun scanSongs(): List<SongBean> = scanSongs(emptyMap(), fullRescan = true)

    /** 默认按 [previousItems] 中 `(uri, size, mtime)` 增量跳过未变更文件；[fullRescan] 为 true 时全量重读。 */
    override suspend fun scanSongs(
        previousItems: Map<String, SongBean>,
        fullRescan: Boolean,
    ): List<SongBean> = withContext(Dispatchers.Default) {
        val roots = readRoots()
        if (roots.isEmpty()) return@withContext emptyList()
        restoreGrants(roots)
        val expansion = access.expand(roots)
        val entries = canonicalEntries(expansion.entries)
        remember(entries)
        if (entries.isEmpty() && expansion.failed.isNotEmpty()) {
            throw IOException("Saved location is no longer accessible: ${expansion.failed.first()}")
        }
        val songs = readSongs(
            entries = entries,
            explicit = false,
            previousItems = if (fullRescan) emptyMap() else previousItems,
            fullRescan = fullRescan,
        )
        if (songs.isEmpty() && entries.isNotEmpty()) {
            throw IOException("Unable to read audio files from the saved locations")
        }
        songs
    }

    /** 只读取本次选择；显式导入的读取失败要让用户看到。 */
    override suspend fun readImportSongs(paths: List<String>): List<SongBean> {
        val uris = paths.map(::normalize).filter(String::isNotEmpty).distinct()
        if (uris.isEmpty()) return emptyList()
        // A new selection may renew a root that was previously revoked in this process.
        restoreGrants(uris, force = true)
        val expansion = access.expand(uris)
        val entries = canonicalEntries(expansion.entries)
        remember(entries)
        if (entries.isEmpty()) {
            throw IOException(
                expansion.failed.firstOrNull()?.let { "Unable to read the selected location: $it" }
                    ?: "The selected location contains no readable audio files",
            )
        }
        return withContext(Dispatchers.Default) { readSongs(entries, explicit = true) }
    }

    /** 保存这次的根（文件或文件夹 URI）；撤销只移除本次新增的根，绝不碰用户的文件。 */
    override suspend fun addImportPaths(paths: List<String>): MediaImportRollback {
        val uris = paths.map(::normalize).filter(String::isNotEmpty).distinct()
        // Do not commit references that are only readable until the process exits.
        if (!access.persist(uris)) {
            throw IOException("Unable to save local file access. Please select the file or folder again.")
        }
        val current = readRoots()
        val added = uris.filter { it !in current }
        writeRoots(current + added)
        return MediaImportRollback { writeRoots(readRoots() - added.toSet()) }
    }

    override suspend fun readSong(path: String, id: Long?): SongBean? = withContext(Dispatchers.Default) {
        readSongOrNull(normalize(path), id, restoreSavedGrant = true)
    }

    /**
     * 索引从数据库恢复后可能直接播放，先恢复原选择根的授权，再打开文件。
     * Restore the picked root's grant before opening, including playback directly from the saved index.
     */
    override suspend fun resolvePlaybackUri(path: String): String? = withContext(Dispatchers.Default) {
        grants.openSavedPath(normalize(path), readRoots())
    }

    // 这些操作需要拥有文件；本地库只引用用户文件，因此不可用（能力清单里也不声明）。
    override fun readTextFile(path: String): String? = null

    override fun writeFile(path: String, bytes: ByteArray): Boolean = false

    override fun deleteFile(path: String): Boolean = false

    override fun exists(path: String): Boolean {
        val normalized = normalize(path)
        if (normalized in knownSizes) return true
        if (normalized.isBlank() || normalized.contains("://")) return false
        return runCatching { SystemFileSystem.metadataOrNull(Path(normalized))?.isRegularFile == true }
            .getOrDefault(false)
    }

    override fun fileSize(path: String): Long = knownSizes[normalize(path)] ?: 0L

    override fun lastModified(path: String): Long = knownModified[normalize(path)] ?: 0L

    /** 库内条目按 URI 路径分组，展示成用户认得的目录名。 */
    override fun parentPath(path: String): String? {
        val folder = displayPath(normalize(path)).substringBeforeLast('/', "")
        return folder.takeIf { it.isNotEmpty() && it != "/" }
    }

    override fun fileNameWithoutExtension(path: String): String {
        val name = displayPath(normalize(path)).substringAfterLast('/')
        return name.substringBeforeLast('.', name)
    }

    private suspend fun readSongs(
        entries: List<LocalUriEntry>,
        explicit: Boolean,
        previousItems: Map<String, SongBean> = emptyMap(),
        fullRescan: Boolean = true,
    ): List<SongBean> {
        if (entries.isEmpty()) return emptyList()
        // 并发前先拍快照，避免多个工作协程重复读 rootsFile 或并发读写可变 Map。
        val savedRoots = readRoots()
        val sizeByUri = knownSizes.toMap()
        val modifiedByUri = knownModified.toMap()
        val results = arrayOfNulls<SongBean>(entries.size)
        val pendingIndices = ArrayList<Int>(entries.size)
        for (index in entries.indices) {
            val entry = entries[index]
            if (!fullRescan) {
                val previous = previousItems[entry.uri]
                if (canReuseOhosSong(previous, entry)) {
                    results[index] = previous
                    continue
                }
            }
            pendingIndices += index
        }
        if (pendingIndices.isEmpty()) {
            return results.filterNotNull()
        }
        val workerCount = OHOS_SCAN_PARALLELISM.coerceAtMost(pendingIndices.size)
        val lock = Mutex()
        var nextCursor = 0
        coroutineScope {
            List(workerCount) {
                async(Dispatchers.Default) {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val index = lock.withLock {
                            if (nextCursor >= pendingIndices.size) -1 else pendingIndices[nextCursor++]
                        }
                        if (index < 0) break
                        val entry = entries[index]
                        val song = readSongOrNull(
                            uri = entry.uri,
                            id = null,
                            restoreSavedGrant = false,
                            savedRoots = savedRoots,
                            sizeByUri = sizeByUri,
                            modifiedByUri = modifiedByUri,
                        )
                        if (song == null && explicit) {
                            throw IOException("Unable to read audio metadata: ${entry.name}")
                        }
                        if (song != null) {
                            lock.withLock { results[index] = song }
                        }
                    }
                }
            }.awaitAll()
        }
        return results.filterNotNull()
    }

    private fun canReuseOhosSong(previous: SongBean?, entry: LocalUriEntry): Boolean {
        if (previous == null) return false
        if (entry.sizeBytes <= 0L || entry.modifiedAtMs <= 0L) return false
        if (previous.size != entry.sizeBytes || previous.dateModified != entry.modifiedAtMs) return false
        if (previous.duration == null && previous.samplingRate == null && previous.bitrate == null) return false
        val cover = previous.coverUrl
        return cover.isNullOrBlank() ||
            cover.startsWith("data:") ||
            runCatching {
                val meta = SystemFileSystem.metadataOrNull(Path(cover))
                meta?.isRegularFile == true && meta.size > 0L
            }.getOrDefault(false)
    }

    private suspend fun readSongOrNull(
        uri: String,
        id: Long?,
        restoreSavedGrant: Boolean = false,
        savedRoots: List<String>? = null,
        sizeByUri: Map<String, Long> = knownSizes,
        modifiedByUri: Map<String, Long> = knownModified,
    ): SongBean? {
        try {
            val readablePath = (if (restoreSavedGrant) {
                grants.openSavedPath(uri, savedRoots ?: readRoots())
            } else {
                access.openPath(uri)
            }) ?: return null
            val name = displayPath(uri).substringAfterLast('/')
            val tags = metadataReader.read(MetadataInput(fileName = name, path = readablePath)) ?: return null
            return SongBean(
                coverUrl = persistCover(tags.coverBytes, tags.coverMimeType),
                albumName = tags.album,
                artistName = tags.artist,
                duration = tags.durationMs?.div(1000L),
                data = uri,
                dateModified = modifiedByUri[uri] ?: modificationTime(readablePath),
                songName = tags.title?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.', name),
                size = sizeByUri[uri] ?: readableFileSize(readablePath),
                id = id,
                bitrate = tags.bitrateKbps,
                samplingRate = tags.sampleRateHz,
                lyric = tags.lyrics?.takeIf { it.isNotBlank() },
                channels = tags.channels ?: 0,
                encoder = tags.encoder,
                genre = tags.genre,
                bitDepth = tags.bitDepth,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: MetadataBackendUnavailableException) {
            throw e
        } catch (_: Exception) {
            return null
        }
    }

    private suspend fun restoreGrants(uris: List<String>, force: Boolean = false) {
        // 失效的根留在列表里，下一次访问或重新选择时仍可恢复，不将失败视为已激活。
        // Keep missing roots so a later access or a new selection can recover them.
        grants.restore(uris, force).forEach { uri ->
            knownSizes.remove(uri)
            knownModified.remove(uri)
        }
    }

    /**
     * 文件选择器和文件夹遍历返回的 URI 可能只在百分号编码上不同。
     * 统一按解码后的路径段重新编码，并按统一 URI 去重，避免同一文件拥有两个 itemKey。
     */
    private fun canonicalEntries(entries: List<LocalUriEntry>): List<LocalUriEntry> =
        entries.map { entry -> entry.copy(uri = canonicalUri(entry.uri)) }.distinctBy { it.uri }

    private fun remember(entries: List<LocalUriEntry>) {
        entries.forEach { entry ->
            knownSizes[entry.uri] = entry.sizeBytes
            knownModified[entry.uri] = entry.modifiedAtMs
        }
    }

    private fun normalize(uri: String): String = uri.trim()

    /** 对路径段做与 DocumentViewPicker 相同的 RFC 3986 编码，scheme/authority/query 保持不变。 */
    private fun canonicalUri(uri: String): String {
        val trimmed = normalize(uri)
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd < 0) return trimmed
        val pathStart = trimmed.indexOf('/', schemeEnd + 3)
        if (pathStart < 0) return trimmed
        val queryStart = trimmed.indexOf('?', pathStart)
        val fragmentStart = trimmed.indexOf('#', pathStart)
        val suffixStart = listOf(queryStart, fragmentStart)
            .filter { it >= 0 }
            .minOrNull() ?: trimmed.length
        val prefix = trimmed.substring(0, pathStart)
        val path = trimmed.substring(pathStart, suffixStart)
        val suffix = trimmed.substring(suffixStart)
        val encodedPath = path.split('/').joinToString("/") { segment -> encodeSegment(decode(segment)) }
        return prefix + encodedPath + suffix
    }

    private fun encodeSegment(segment: String): String {
        if (segment.isEmpty()) return segment
        val hex = "0123456789ABCDEF"
        val bytes = segment.encodeToByteArray()
        val out = StringBuilder(bytes.size * 3)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            val unescaped = value < 0x80 && (
                char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' ||
                    char == '-' || char == '_' || char == '.' || char == '!' || char == '~' ||
                    char == '*' || char == '\'' || char == '(' || char == ')'
                )
            if (unescaped) {
                out.append(char)
            } else {
                out.append('%')
                out.append(hex[value shr 4])
                out.append(hex[value and 0x0F])
            }
        }
        return out.toString()
    }

    /** URI 变成可展示路径：去 scheme/authority，剥掉沙箱前缀，并解码百分号转义。 */
    private fun displayPath(uri: String): String {
        val withoutScheme = uri.substringAfter("://", uri)
        val withoutAuthority = withoutScheme.substringAfter('/', withoutScheme)
        val decoded = decode(withoutAuthority)
        val stripped = DISPLAY_PREFIXES
            .firstOrNull { decoded.startsWith(it) }
            ?.let { decoded.removePrefix(it) }
            ?: decoded
        return "/$stripped"
    }

    private fun decode(value: String): String {
        if (!value.contains('%')) return value
        val bytes = ArrayList<Byte>(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%' && index + 3 <= value.length) {
                val code = value.substring(index + 1, index + 3).toIntOrNull(16)
                if (code != null) {
                    bytes.add(code.toByte())
                    index += 3
                    continue
                }
            }
            char.toString().encodeToByteArray().forEach { bytes.add(it) }
            index++
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun readRoots(): List<String> = runCatching {
        val file = Path(rootsFile)
        if (SystemFileSystem.metadataOrNull(file)?.isRegularFile != true) return@runCatching emptyList()
        val source = SystemFileSystem.source(file).buffered()
        val text = try {
            source.readString()
        } finally {
            source.close()
        }
        text.lineSequence().map(String::trim).filter(String::isNotEmpty).distinct().toList()
    }.getOrDefault(emptyList())

    private fun writeRoots(uris: List<String>) {
        val file = Path(rootsFile)
        file.parent?.let { parent -> SystemFileSystem.createDirectories(parent) }
        val sink = SystemFileSystem.sink(file).buffered()
        try {
            sink.write(uris.distinct().joinToString("\n").encodeToByteArray())
        } finally {
            sink.close()
        }
    }

    private fun readableFileSize(path: String): Long = runCatching {
        SystemFileSystem.metadataOrNull(Path(path))?.size ?: 0L
    }.getOrDefault(0L)

    /**
     * 把内嵌封面落到缓存文件，索引只存短路径；避免把数 MB base64 写进数据库并在每次启动时读回。
     * Falls back to a data URI only if the cache directory cannot be written.
     */
    private suspend fun persistCover(bytes: ByteArray?, mimeType: String?): String? {
        if (bytes == null || bytes.isEmpty()) return null
        if (coverCacheDirectory.isEmpty()) return coverDataUri(bytes, mimeType)
        val extension = when (mimeType?.substringBefore(';')?.trim()?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
        return runCatching {
            val hash = StableHash.sha256Hex(bytes)
            val file = Path(coverCacheDirectory, "local_$hash.$extension")
            val existing = SystemFileSystem.metadataOrNull(file)
            if (existing?.isRegularFile == true && existing.size == bytes.size.toLong()) {
                return@runCatching file.toString()
            }
            SystemFileSystem.createDirectories(Path(coverCacheDirectory))
            val seq = coverTempLock.withLock { ++coverTempSequence }
            val temp = Path(coverCacheDirectory, ".local_${hash}_$seq.tmp")
            try {
                SystemFileSystem.sink(temp).buffered().use { sink -> sink.write(bytes) }
                SystemFileSystem.atomicMove(temp, file)
            } catch (error: Throwable) {
                runCatching { SystemFileSystem.delete(temp, mustExist = false) }
                throw error
            }
            file.toString()
        }.getOrElse { coverDataUri(bytes, mimeType) }
    }

    private fun modificationTime(path: String): Long = memScoped {
        val info = alloc<stat>()
        if (stat(path, info.ptr) != 0) return@memScoped 0L
        // musl 用 st_mtim 结构体保存时间，st_mtime 宏不会被 cinterop 绑定。
        info.st_mtim.tv_sec * 1000L
    }

    private companion object {
        /** 并发读取上限；保持远低于 ArkTS FdPool 的 FD_MAX=32。 */
        const val OHOS_SCAN_PARALLELISM = 4

        /** 授权 URI 常见的前缀；去掉后剩下的就是用户认得的目录结构。 */
        val DISPLAY_PREFIXES = listOf(
            "data/storage/el2/base/files/",
            "data/storage/el2/base/",
            "data/storage/el2/cloud/",
            "data/storage/el2/",
            "storage/Users/currentUser/",
        )
    }
}

private fun coverDataUri(bytes: ByteArray?, mimeType: String?): String? {
    if (bytes == null || bytes.isEmpty()) return null
    val resolved = mimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
    return "data:$resolved;base64,${Base64.encode(bytes)}"
}
