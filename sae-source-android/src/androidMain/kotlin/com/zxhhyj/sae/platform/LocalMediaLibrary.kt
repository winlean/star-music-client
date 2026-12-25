package com.zxhhyj.sae.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.playback.PlaybackFormats
import com.zxhhyj.sae.data.media.metadata.MetadataReader
import com.zxhhyj.sae.data.media.metadata.MetadataBackendUnavailableException
import com.zxhhyj.sae.data.media.metadata.MetadataInput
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
import com.zxhhyj.sae.util.StableHash
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * Android MediaStore discovery and metadata reads through an injected reader.
 */
class LocalMediaLibrary(
    private val context: Context,
    private val metadataReader: MetadataReader,
    private val coverCacheDirectory: () -> File = { File(context.cacheDir, "cover") },
    private val rootsFile: File = File(context.filesDir, "local_roots.txt"),
    private val importedCopyDirectory: File = File(context.filesDir, "imported-local"),
) : MediaLibrary {
    override val localStoreCapabilities: Set<LocalStoreCapability> = LocalStoreProfiles.android

    /** 滑动并发窗口读取 MediaStore 歌曲，并合并手动导入的根路径（按规范路径去重）。 */
    override suspend fun scanSongs(): List<SongBean> = scanSongs(emptyMap(), fullRescan = true)

    /** 默认按 [previousItems] 中 `(data, size, dateModified)` 增量跳过未变更文件；[fullRescan] 为 true 时全量重读。 */
    override suspend fun scanSongs(
        previousItems: Map<String, SongBean>,
        fullRescan: Boolean,
    ): List<SongBean> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        // 音乐库标记 + 能力表 MIME；路径扩展名还会在游标读取时按同一张表过滤。
        val selectionBuilder = StringBuilder("${MediaStore.Audio.Media.IS_MUSIC}!=0")
        PlaybackFormats.supportedMimeTypes.forEach { mime ->
            selectionBuilder.append(" or ${MediaStore.Audio.Media.MIME_TYPE}='$mime'")
        }

        val cursorMap = LinkedHashMap<String, ImportCandidate>()
        val seenCanonical = HashSet<String>()
        val canonicalParentCache = HashMap<String, String>()
        fun addCandidate(candidate: ImportCandidate) {
            val canonical = canonicalKeyFor(candidate.file.absolutePath, canonicalParentCache)
            if (seenCanonical.add(canonical)) {
                cursorMap[candidate.file.absolutePath] = candidate
            }
        }
        val mediaStoreProjection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        val cursor = resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            mediaStoreProjection,
            selectionBuilder.toString(),
            null,
            null,
        ) ?: throw IOException("MediaStore audio query returned no cursor")
        cursor.use {
            val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val sizeIndex = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val modifiedIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val data = cursor.getString(dataIndex) ?: throw IOException("MediaStore did not provide a readable audio path")
                if (!PlaybackFormats.supportsFileName(data)) continue
                val sizeBytes = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null
                val modifiedSec = if (modifiedIndex >= 0 && !cursor.isNull(modifiedIndex)) cursor.getLong(modifiedIndex) else null
                addCandidate(
                    ImportCandidate(
                        file = File(data),
                        mediaStoreId = cursor.getLong(idIndex),
                        sizeBytes = sizeBytes,
                        modifiedAt = modifiedSec,
                        modifiedInSeconds = true,
                    ),
                )
            }
        }

        // 手动导入的目录/文件根：单个失效根跳过，不破坏 MediaStore 扫描结果。
        readRoots().forEach { root ->
            currentCoroutineContext().ensureActive()
            val candidates = try {
                expandImportRoot(root).candidates
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Skipping unreadable import root: $root", error)
                emptyList()
            }
            candidates.forEach(::addCandidate)
        }

        val reuseIndex = if (fullRescan) emptyMap() else previousItems
        val parallelism = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        mapConcurrently(cursorMap.values.toList(), parallelism) { candidate ->
            if (!fullRescan) {
                val previous = reuseIndex[candidate.file.absolutePath]
                if (previous != null) {
                    val sizeBytes = candidate.sizeBytes ?: candidate.file.length()
                    val modifiedAt = candidate.modifiedAt ?: candidate.file.lastModified()
                    if (canReuseAndroidSong(
                            previous = previous,
                            sizeBytes = sizeBytes,
                            modifiedValue = modifiedAt,
                            modifiedInSeconds = candidate.modifiedInSeconds,
                            coverExists = { coverPath -> File(coverPath).let { it.isFile && it.length() > 0L } },
                        )
                    ) {
                        return@mapConcurrently previous
                    }
                }
            }
            val song = readCandidateSong(candidate)
            if (song == null && candidate.mediaStoreId != null) {
                throw IOException("Unable to read audio metadata: ${candidate.file.name}")
            }
            song
        }.filterNotNull()
    }

    /** 仅枚举本次用户选择的文件或文件夹；若无可读音频则报错，避免空快照掩盖权限或格式问题。 */
    override suspend fun readImportSongs(paths: List<String>): List<SongBean> = withContext(Dispatchers.IO) {
        val roots = paths.map(String::trim).filter(String::isNotEmpty).distinct()
        if (roots.isEmpty()) return@withContext emptyList()
        val seen = HashSet<String>()
        val canonicalParentCache = HashMap<String, String>()
        val candidates = mutableListOf<ImportCandidate>()
        var unsupportedCount = 0
        var lastError: Exception? = null
        for (root in roots) {
            currentCoroutineContext().ensureActive()
            val outcome = expandImportRoot(root)
            unsupportedCount += outcome.unsupportedCount
            if (outcome.lastError != null) lastError = outcome.lastError
            for (candidate in outcome.candidates) {
                if (seen.add(canonicalKeyFor(candidate.file.absolutePath, canonicalParentCache))) {
                    candidates += candidate
                }
            }
        }
        if (candidates.isEmpty()) {
            throw buildEmptyImportException(unsupportedCount, lastError)
        }
        val parallelism = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        mapConcurrently(candidates, parallelism) { candidate ->
            readCandidateSong(candidate)
                ?: throw IOException("Unable to read audio metadata: ${candidate.file.name}")
        }
    }

    private suspend fun readCandidateSong(candidate: ImportCandidate): SongBean? {
        val direct = readSong(candidate.file.absolutePath, candidate.mediaStoreId)
        if (direct != null) return direct
        val fallbackUri = candidate.fallbackUri ?: return null
        val suffix = candidate.suffix ?: return null
        if (canOpenForRead(candidate.file)) return null
        return when (val copied = copyContentAudioToLocal(fallbackUri, suffix)) {
            is CopyAudioOutcome.Copied -> readSong(copied.file.absolutePath, id = null)
            is CopyAudioOutcome.Failed -> null
        }
    }

    /** 增量保存手动导入的根路径/URI；回滚时仅移除本次新增条目。 */
    override suspend fun addImportPaths(paths: List<String>): MediaImportRollback = withContext(Dispatchers.IO) {
        val normalized = paths.map(String::trim).filter(String::isNotEmpty).distinct()
        normalized.forEach { raw ->
            if (raw.startsWith("content://", ignoreCase = true)) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        Uri.parse(raw),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
        }
        val current = readRoots()
        val added = normalized.filter { it !in current }
        writeRoots(current + added)
        MediaImportRollback { writeRoots(readRoots() - added.toSet()) }
    }

    /** 通过文件路径读取 TagLib 标签，避免把整首歌曲读进 JVM 内存。 / Reads TagLib metadata from a path without loading an entire track into JVM memory. */
    override suspend fun readSong(path: String, id: Long?): SongBean? = withContext(Dispatchers.IO) {
        try {
            val songFile = File(path)
            if (!songFile.isFile) return@withContext null
            val tags = metadataReader.read(MetadataInput(fileName = songFile.name, path = songFile.absolutePath))
                ?: return@withContext null
            currentCoroutineContext().ensureActive()

            val songName = tags.title ?: songFile.nameWithoutExtension
            val lyric = tags.lyrics

            SongBean(
                coverUrl = extractCover(tags.coverBytes, tags.coverMimeType)?.path,
                albumName = tags.album,
                artistName = tags.artist,
                duration = tags.durationMs?.div(1000),
                data = path,
                dateModified = songFile.lastModified(),
                songName = songName,
                size = songFile.length(),
                id = id,
                bitrate = tags.bitrateKbps,
                samplingRate = tags.sampleRateHz,
                lyric = lyric,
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
            null
        }
    }

    /**
     * 先按原始封面字节 SHA-256 查缓存；未命中时直接落盘原字节，不做大图解码与 JPEG 重编码。
     */
    private fun extractCover(coverBytes: ByteArray?, mimeType: String?): File? {
        if (coverBytes == null || coverBytes.isEmpty()) return null
        return runCatching {
            val dir = coverCacheDirectory()
            val hash = StableHash.sha256Hex(coverBytes)
            val extension = resolveCoverExtension(coverBytes, mimeType)
            val coverFile = File(dir, "local_$hash.$extension")
            if (coverFile.isFile && coverFile.length() > 0L) return@runCatching coverFile
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val temp = File(dir, ".local_${hash}_${coverTempSequence.incrementAndGet()}.tmp")
            try {
                FileOutputStream(temp).use { output ->
                    output.write(coverBytes)
                }
                if (!temp.renameTo(coverFile)) {
                    temp.copyTo(coverFile, overwrite = true)
                    temp.delete()
                }
            } catch (error: Throwable) {
                temp.delete()
                throw error
            }
            coverFile
        }.getOrNull()
    }

    override fun readTextFile(path: String): String? =
        runCatching { File(path).readText() }.getOrNull()

    override fun writeFile(path: String, bytes: ByteArray): Boolean = runCatching {
        val file = File(path)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        true
    }.getOrDefault(false)

    /**
     * 删除文件。
     *
     * PLATFORM: MediaStore delete-request best effort —— `MediaStore.createDeleteRequest` 需要
     * 一个 Activity 来接收 `IntentSender` 回调，平台契约里拿不到 Activity，
     * 因此这里只做 `File.delete()`；成功后由调用方（DeleteSongDialog）同步内存里的媒体库状态。
     */
    override fun deleteFile(path: String): Boolean {
        return runCatching { File(path).delete() }.getOrDefault(false)
    }

    override fun exists(path: String): Boolean = runCatching { File(path).exists() }.getOrDefault(false)

    override fun fileSize(path: String): Long =
        runCatching { File(path).length() }.getOrDefault(0L)

    override fun lastModified(path: String): Long =
        runCatching { File(path).lastModified() }.getOrDefault(0L)

    override fun parentPath(path: String): String? = runCatching { File(path).parent }.getOrNull()

    override fun fileNameWithoutExtension(path: String): String =
        runCatching { File(path).nameWithoutExtension }.getOrDefault("")

    private fun canonicalPathOf(path: String): String =
        runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }

    /** 按目录缓存 canonicalPath，避免同目录下成百上千首歌重复触发目录软链接解析。 */
    private fun canonicalKeyFor(path: String, parentCache: MutableMap<String, String>): String {
        val file = File(path)
        val parent = file.parent ?: return canonicalPathOf(path)
        val canonicalParent = parentCache.getOrPut(parent) { canonicalPathOf(parent) }
        return File(canonicalParent, file.name).path
    }

    private fun readRoots(): List<String> = runCatching {
        if (!rootsFile.isFile) return@runCatching emptyList()
        rootsFile.readLines().map(String::trim).filter(String::isNotEmpty).distinct()
    }.getOrDefault(emptyList())

    private fun writeRoots(roots: List<String>) {
        rootsFile.parentFile?.mkdirs()
        val temp = File(rootsFile.parentFile ?: context.filesDir, ".${rootsFile.name}.tmp")
        temp.writeText(roots.distinct().joinToString("\n"))
        if (!temp.renameTo(rootsFile)) {
            temp.copyTo(rootsFile, overwrite = true)
            temp.delete()
        }
    }

    private suspend fun expandImportRoot(raw: String): ImportExpandOutcome {
        if (!raw.startsWith("content://", ignoreCase = true)) {
            val direct = resolveDirectFile(raw) ?: return ImportExpandOutcome()
            return expandDirectPath(direct)
        }
        val uri = Uri.parse(raw)
        if (DocumentsContract.isTreeUri(uri)) {
            // Android 11+ FUSE 分区存储下目录本身通常 exists()/canRead()==true，但 listFiles() 会静默隐藏
            // 非本应用文件；因此 tree URI 必须经 SAF DocumentsContract 遍历，再对每个可读子节点优先直读。
            val treeOutcome = expandContentTree(uri)
            if (treeOutcome.candidates.isNotEmpty() || treeOutcome.unsupportedCount > 0 || treeOutcome.lastError == null) {
                return treeOutcome
            }
            val direct = resolveDirectFile(raw)
            if (direct != null && direct.isDirectory && direct.canRead()) {
                val fallback = expandDirectPath(direct)
                if (fallback.candidates.isNotEmpty() || fallback.unsupportedCount > 0) return fallback
            }
            return treeOutcome
        }
        val direct = resolveDirectFile(raw)
        if (direct != null && direct.isFile) {
            if (!PlaybackFormats.supportsFileName(direct.name)) {
                return ImportExpandOutcome(unsupportedCount = 1)
            }
            if (canOpenForRead(direct)) {
                return ImportExpandOutcome(candidates = listOf(ImportCandidate(file = direct)))
            }
        }
        return resolveContentDocument(uri)
    }

    private fun expandDirectPath(direct: File): ImportExpandOutcome {
        if (!direct.exists() || !direct.canRead()) return ImportExpandOutcome()
        if (direct.isDirectory) {
            val matched = mutableListOf<ImportCandidate>()
            var unsupported = 0
            direct.walkTopDown().forEach { file ->
                // 先按文件名过滤再做文件系统 stat/打开校验，避免对封面、歌词等非音频文件做无效 I/O。
                val supported = PlaybackFormats.supportsFileName(file.name)
                if (!supported) {
                    if (isLikelyAudioFileName(file.name) && file.isFile) {
                        unsupported += 1
                    }
                    return@forEach
                }
                if (file.isFile) {
                    matched += ImportCandidate(file = file)
                }
            }
            return ImportExpandOutcome(candidates = matched, unsupportedCount = unsupported)
        }
        if (!direct.isFile) return ImportExpandOutcome()
        if (!PlaybackFormats.supportsFileName(direct.name)) {
            return ImportExpandOutcome(unsupportedCount = 1)
        }
        return if (canOpenForRead(direct)) {
            ImportExpandOutcome(candidates = listOf(ImportCandidate(file = direct)))
        } else {
            ImportExpandOutcome()
        }
    }

    private fun resolveDirectFile(raw: String): File? {
        if (raw.startsWith("/")) return File(raw)
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        if (uri.scheme.equals("file", ignoreCase = true)) {
            return uri.path?.let(::File)
        }
        if (!uri.scheme.equals("content", ignoreCase = true)) return null
        val docId = runCatching {
            if (DocumentsContract.isTreeUri(uri)) {
                DocumentsContract.getTreeDocumentId(uri)
            } else if (DocumentsContract.isDocumentUri(context, uri)) {
                DocumentsContract.getDocumentId(uri)
            } else {
                null
            }
        }.getOrNull() ?: return null
        return resolveStorageDocumentPath(uri.authority, docId, Environment.getExternalStorageDirectory())
    }

    private suspend fun expandContentTree(treeUri: Uri): ImportExpandOutcome {
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (error: Exception) {
            Log.w(TAG, "Unable to read tree document id: $treeUri", error)
            return ImportExpandOutcome(lastError = error)
        }
        val resolver = context.contentResolver
        val result = mutableListOf<ImportCandidate>()
        val queue = ArrayDeque<String>()
        val visited = HashSet<String>()
        queue.add(rootDocId)
        var unsupportedCount = 0
        var lastError: Exception? = null
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val parentDocId = queue.removeFirst()
            if (!visited.add(parentDocId)) continue
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val cursor = try {
                resolver.query(childrenUri, projection, null, null, null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Failed to query directory children: $childrenUri", error)
                lastError = error
                continue
            }
            if (cursor == null) {
                lastError = IOException("Directory query returned no cursor")
                continue
            }
            cursor.use {
                val idIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = it.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (it.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val childId = (if (idIdx >= 0) it.getString(idIdx) else null) ?: continue
                    val mime = if (mimeIdx >= 0) it.getString(mimeIdx) else null
                    val name = if (nameIdx >= 0) it.getString(nameIdx).orEmpty() else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        queue.add(childId)
                        continue
                    }
                    val suffix = resolveAudioSuffix(name, mime)
                    if (suffix == null) {
                        if (mime?.startsWith("audio/", ignoreCase = true) == true || isLikelyAudioFileName(name)) {
                            unsupportedCount += 1
                        }
                        continue
                    }
                    val directChild = resolveStorageDocumentPath(
                        treeUri.authority,
                        childId,
                        Environment.getExternalStorageDirectory(),
                    )
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    if (directChild != null &&
                        PlaybackFormats.supportsFileName(directChild.name) &&
                        directChild.isFile
                    ) {
                        // 正常路径跳过预先 open()+close() 探测；若读取失败且确实不可直读，再回退拷贝 docUri。
                        result += ImportCandidate(file = directChild, fallbackUri = docUri, suffix = suffix)
                        continue
                    }
                    when (val copied = copyContentAudioToLocal(docUri, suffix)) {
                        is CopyAudioOutcome.Copied -> result += ImportCandidate(file = copied.file)
                        is CopyAudioOutcome.Failed -> lastError = copied.error
                    }
                }
            }
        }
        return ImportExpandOutcome(candidates = result, unsupportedCount = unsupportedCount, lastError = lastError)
    }

    private suspend fun resolveContentDocument(uri: Uri): ImportExpandOutcome {
        val resolver = context.contentResolver
        val displayName = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Unable to query display name for $uri", error)
            ""
        }
        val mime = try {
            resolver.getType(uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Unable to query MIME type for $uri", error)
            null
        }
        val suffix = resolveAudioSuffix(displayName, mime)
            ?: return ImportExpandOutcome(unsupportedCount = 1)
        return when (val copied = copyContentAudioToLocal(uri, suffix)) {
            is CopyAudioOutcome.Copied -> ImportExpandOutcome(candidates = listOf(ImportCandidate(file = copied.file)))
            is CopyAudioOutcome.Failed -> ImportExpandOutcome(lastError = copied.error)
        }
    }

    private suspend fun copyContentAudioToLocal(uri: Uri, suffix: String): CopyAudioOutcome {
        val resolver = context.contentResolver
        importedCopyDirectory.mkdirs()
        val hash = StableHash.sha256Hex(uri.toString().encodeToByteArray())
        val target = File(importedCopyDirectory, "import_$hash.$suffix")
        if (target.isFile && target.length() > 0L) return CopyAudioOutcome.Copied(target)
        val temp = File(importedCopyDirectory, ".import_$hash.tmp")
        return try {
            val input = resolver.openInputStream(uri)
                ?: return CopyAudioOutcome.Failed(IOException("Unable to open selected audio stream"))
            input.use { stream ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = stream.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            if (temp.length() <= 0L) {
                temp.delete()
                return CopyAudioOutcome.Failed(IOException("Selected audio file is empty"))
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            CopyAudioOutcome.Copied(target)
        } catch (cancelled: CancellationException) {
            temp.delete()
            throw cancelled
        } catch (error: Exception) {
            temp.delete()
            Log.w(TAG, "Failed to copy content audio: $uri", error)
            CopyAudioOutcome.Failed(error)
        }
    }

    private fun canOpenForRead(file: File): Boolean = runCatching {
        FileInputStream(file).use { }
        true
    }.getOrDefault(false)

    private companion object {
        const val TAG = "LocalMediaLibrary"
        val coverTempSequence = AtomicLong(0L)
    }
}

/** 固定数量的协程工作池按滑动窗口并发映射 [items]，避免 `chunked().awaitAll()` 的木桶等待并保持原顺序。 */
internal suspend fun <T, R> mapConcurrently(
    items: List<T>,
    parallelism: Int,
    transform: suspend (T) -> R,
): List<R> {
    if (items.isEmpty()) return emptyList()
    val workerCount = parallelism.coerceAtLeast(1).coerceAtMost(items.size)
    if (workerCount == 1) {
        return items.map { item ->
            currentCoroutineContext().ensureActive()
            transform(item)
        }
    }
    val lock = Mutex()
    var nextIndex = 0
    val results = arrayOfNulls<Any?>(items.size)
    coroutineScope {
        val workers = List(workerCount) {
            async {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val index = lock.withLock {
                        if (nextIndex >= items.size) -1 else nextIndex++
                    }
                    if (index < 0) break
                    val value = transform(items[index])
                    lock.withLock { results[index] = value }
                }
            }
        }
        workers.awaitAll()
    }
    @Suppress("UNCHECKED_CAST")
    return List(items.size) { index -> results[index] as R }
}

internal data class ImportCandidate(
    val file: File,
    val mediaStoreId: Long? = null,
    val fallbackUri: Uri? = null,
    val suffix: String? = null,
    val sizeBytes: Long? = null,
    val modifiedAt: Long? = null,
    val modifiedInSeconds: Boolean = false,
)

internal fun canReuseAndroidSong(
    previous: SongBean?,
    sizeBytes: Long?,
    modifiedValue: Long?,
    modifiedInSeconds: Boolean,
    coverExists: (String) -> Boolean,
): Boolean {
    if (previous == null) return false
    if (sizeBytes == null || sizeBytes <= 0L || modifiedValue == null || modifiedValue <= 0L) return false
    if (previous.size != sizeBytes || previous.dateModified <= 0L) return false
    if (previous.duration == null && previous.samplingRate == null && previous.bitrate == null) return false
    val matchesTime = if (modifiedInSeconds) {
        previous.dateModified / 1_000L == modifiedValue
    } else {
        previous.dateModified == modifiedValue
    }
    if (!matchesTime) return false
    val cover = previous.coverUrl
    return cover.isNullOrBlank() || cover.startsWith("data:") || coverExists(cover)
}

internal data class ImportExpandOutcome(
    val candidates: List<ImportCandidate> = emptyList(),
    val unsupportedCount: Int = 0,
    val lastError: Exception? = null,
)

private sealed interface CopyAudioOutcome {
    data class Copied(val file: File) : CopyAudioOutcome
    data class Failed(val error: Exception) : CopyAudioOutcome
}

private val UNSUPPORTED_KNOWN_AUDIO_SUFFIXES = setOf(
    "mp4", "m4b", "m4p", "m4r", "mov", "webm", "wma", "asf", "ape", "wv", "wvc",
    "amr", "awb", "3gp", "3gpp", "mid", "midi", "oga", "spx", "dsf", "dff", "ac3",
    "eac3", "dts", "au", "snd", "ra", "rm",
)

internal fun isLikelyAudioFileName(fileName: String): Boolean {
    val ext = fileName.substringBefore('?').substringBefore('#')
        .substringAfterLast('.', missingDelimiterValue = "")
        .lowercase()
    return ext.isNotEmpty() && ext in UNSUPPORTED_KNOWN_AUDIO_SUFFIXES
}

internal fun resolveStorageDocumentPath(
    authority: String?,
    docId: String?,
    primaryRoot: File,
): File? {
    if (authority.isNullOrBlank() || docId.isNullOrBlank()) return null
    return when (authority) {
        "com.android.externalstorage.documents" -> {
            val parts = docId.split(':', limit = 2)
            if (parts.size != 2) return null
            val volume = parts[0]
            val relative = parts[1].trimStart('/')
            when {
                volume.equals("primary", ignoreCase = true) -> File(primaryRoot, relative)
                volume.equals("home", ignoreCase = true) -> File(primaryRoot, if (relative.isEmpty()) "Documents" else "Documents/$relative")
                else -> File("/storage/$volume", relative)
            }
        }
        "com.android.providers.downloads.documents" -> {
            if (docId.startsWith("raw:")) File(docId.removePrefix("raw:")) else null
        }
        else -> null
    }
}

internal fun resolveAudioSuffix(
    displayName: String,
    mimeType: String?,
    extensionForMime: (String) -> String? = { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) },
): String? {
    val name = displayName.substringBefore('?').substringBefore('#')
        .substringAfterLast('/').substringAfterLast('\\')
    val ext = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    if (ext.isNotEmpty() && PlaybackFormats.supportsFileName("track.$ext")) return ext
    val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    val mapped = when (normalized) {
        "audio/mpeg", "audio/mp3", "audio/mpeg3", "audio/x-mpeg", "audio/x-mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/mp4a-latm" -> "m4a"
        "audio/aac", "audio/aacp", "audio/vnd.dlna.adts" -> "aac"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "wav"
        "audio/ogg", "application/ogg", "audio/vorbis", "audio/x-vorbis+ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/aiff", "audio/x-aiff" -> "aiff"
        "audio/x-matroska", "audio/matroska" -> "mka"
        "" -> null
        else -> extensionForMime(normalized)?.lowercase()
    }
    return mapped?.takeIf { PlaybackFormats.supportsFileName("track.$it") }
}

internal fun resolveCoverExtension(coverBytes: ByteArray, mimeType: String?): String = when (
    mimeType?.substringBefore(';')?.trim()?.lowercase()
) {
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "image/jpeg", "image/jpg" -> "jpg"
    else -> sniffImageExtension(coverBytes) ?: "jpg"
}

private fun sniffImageExtension(bytes: ByteArray): String? = when {
    bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
        bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() &&
        bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte() -> "png"
    bytes.size >= 3 &&
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "jpg"
    bytes.size >= 4 &&
        bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == '8'.code.toByte() -> "gif"
    bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte() -> "webp"
    else -> null
}

internal fun buildEmptyImportException(unsupportedCount: Int, lastError: Exception?): IOException = when {
    lastError != null -> IOException(
        "Unable to read selected audio: ${lastError.message ?: lastError::class.simpleName}",
        lastError,
    )
    unsupportedCount > 0 -> IOException(
        "Unsupported audio format (supported: ${PlaybackFormats.supportedSuffixes.joinToString(", ")})",
    )
    else -> IOException("The selected location contains no readable audio files")
}
