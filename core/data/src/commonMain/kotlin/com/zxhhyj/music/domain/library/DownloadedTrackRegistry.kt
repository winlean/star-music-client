package com.zxhhyj.music.domain.library

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.zxhhyj.music.data.settings.mutableSettingStateOf
import com.zxhhyj.music.domain.model.song.encodeSongKey
import com.zxhhyj.music.platform.downloadedFileExists
import com.zxhhyj.music.platform.removeDownloadedFile
import kotlinx.serialization.Serializable

/**
 * 已显式下载到本机的云曲目。
 *
 * 只记录「用户主动下载」的文件；播放器临时缓存不在此列，避免「移除本地副本」误删缓存。
 * Only explicit downloads live here; playback caches stay out so "remove local copy" never
 * deletes a transient cache file.
 */
@Serializable
data class DownloadedTrack(
    val cacheKey: String,
    val location: String,
    val size: Long = 0L,
    val songName: String = "",
    /** 云来源 ID（内嵌服务器与账号），新基线显式保存，不从 cacheKey 推断。 */
    val sourceId: String = "",
    val itemKey: String = "",
    val ownerUserId: String = "",
    val serverUrl: String = "",
    val mimeType: String? = null,
) {
    val isValid: Boolean get() = sourceId.isNotBlank() && itemKey.isNotBlank()
}

fun DownloadedTrack.belongsTo(sourceId: String): Boolean = sourceId.isNotBlank() && this.sourceId == sourceId

/** 把下载记录还原为可入队的歌曲；归属使用来源 ID，不依赖在线账号校验。 */
fun DownloadedTrack.toSongBean(): com.zxhhyj.sae.domain.model.song.SongBean {
    val owner = sourceId
    return com.zxhhyj.sae.domain.model.song.SongBean(
        coverUrl = null,
        albumName = null,
        artistName = null,
        duration = null,
        data = itemKey,
        dateModified = 0L,
        songName = songName,
        size = size,
        id = null,
        bitrate = null,
        samplingRate = null,
        lyric = null,
        channels = 0,
        encoder = null,
        genre = null,
        bitDepth = null,
        sourceId = owner,
        mimeType = mimeType,
    )
}

/** 纯函数：记录一次下载（同一 key 覆盖旧记录，不重复堆积）。 */
fun List<DownloadedTrack>.withDownloadedTrack(track: DownloadedTrack): List<DownloadedTrack> =
    filterNot { it.cacheKey == track.cacheKey } + track

/** 纯函数：查找某首歌的下载记录。 */
fun List<DownloadedTrack>.downloadedTrackOf(cacheKey: String): DownloadedTrack? =
    firstOrNull { it.cacheKey == cacheKey }

/**
 * 纯函数：移除本地副本。只有文件删除成功才撤销登记；失败时原列表原样返回，保证登记与文件一致。
 * Pure function: remove a local copy. The registration is dropped only after the file deletion succeeds;
 * on failure the original list is returned unchanged so registration and file state stay consistent.
 */
fun List<DownloadedTrack>.withoutLocalCopy(
    cacheKey: String,
    deleteFile: (String) -> Boolean,
): Pair<List<DownloadedTrack>, Boolean> {
    val entry = downloadedTrackOf(cacheKey) ?: return this to false
    if (!deleteFile(entry.location)) return this to false
    return filterNot { it.cacheKey == cacheKey } to true
}

/** 纯函数：移除记录，返回新列表与被移除的条目。 */
fun List<DownloadedTrack>.withoutDownloadedTrack(cacheKey: String): Pair<List<DownloadedTrack>, DownloadedTrack?> {
    val entry = downloadedTrackOf(cacheKey) ?: return this to null
    return filterNot { it.cacheKey == cacheKey } to entry
}

/** 持久化的下载登记表；键为云曲目缓存键（song.data）。 */
object DownloadedTrackRegistry {

    private var tracks by mutableSettingStateOf(
        key = "StarMusicDownloadedTracks",
        initialValue = emptyList<DownloadedTrack>(),
    )

    fun all(): List<DownloadedTrack> = tracks

    private val byKey by derivedStateOf { tracks.associateBy { it.cacheKey } }

    fun find(cacheKey: String): DownloadedTrack? = byKey[cacheKey]

    /** 只返回属于指定账号来源的下载记录；未登录/无来源时不可见。 */
    fun visibleTo(sourceId: String?): List<DownloadedTrack> =
        if (sourceId.isNullOrBlank()) emptyList() else tracks.filter { it.belongsTo(sourceId) }

    /** 可用本地副本（登记存在且文件仍在）。 / A usable local copy whose file still exists. */
    fun playable(cacheKey: String): DownloadedTrack? =
        find(cacheKey)?.takeIf { it.isValid && downloadedFileExists(it.location) }

    fun playableFor(sourceId: String, itemKey: String): DownloadedTrack? =
        playable(encodeSongKey(sourceId, itemKey))?.takeIf { it.belongsTo(sourceId) }

    fun record(
        cacheKey: String,
        location: String,
        size: Long,
        songName: String,
        sourceId: String = "",
        itemKey: String = "",
        ownerUserId: String = "",
        serverUrl: String = "",
        mimeType: String? = null,
    ) {
        require(sourceId.isNotBlank() && itemKey.isNotBlank()) {
            "下载登记必须包含明确的来源和曲目标识"
        }
        tracks = tracks.withDownloadedTrack(
            DownloadedTrack(
                cacheKey = cacheKey,
                location = location,
                size = size,
                songName = songName,
                sourceId = sourceId,
                itemKey = itemKey,
                ownerUserId = ownerUserId,
                serverUrl = serverUrl,
                mimeType = mimeType,
            ),
        )
    }

    /**
     * 显式移除本地副本：先删文件，成功后才撤销登记；不触碰云端文件、索引或队列。
     * Explicitly remove a local copy: delete the file first, then drop the registration.
     * Cloud object, index and queue are untouched.
     */
    fun removeLocalCopy(cacheKey: String, ownerSourceId: String? = null): Boolean =
        removeLocalCopyFor(cacheKey, currentDownloadSourceId())

    /**
     * 底层统一用「实际当前账号身份」授权，绝不接受歌曲自身 sourceId 或调用方传入的来源作为授权依据。
     * 未登录/已退出（identity 为空）时拒绝删除，避免旧歌曲菜单或切号后的页面误删其他账号文件。
     */
    internal fun removeLocalCopyFor(cacheKey: String, identity: String?): Boolean {
        val entry = find(cacheKey) ?: return false
        if (!canRemoveLocalCopy(entry, identity)) return false
        val (next, removed) = tracks.withoutLocalCopy(cacheKey) { removeDownloadedFile(it) }
        if (removed) tracks = next
        return removed
    }

    fun remove(cacheKey: String): DownloadedTrack? {
        val (next, removed) = tracks.withoutDownloadedTrack(cacheKey)
        if (removed != null) tracks = next
        return removed
    }
}

/** 删除本地副本的授权只由实际当前身份决定，歌曲自身来源或调用方参数都不参与。 */
internal fun canRemoveLocalCopy(entry: DownloadedTrack?, identity: String?): Boolean {
    val current = identity?.takeIf { it.isNotBlank() } ?: return false
    return entry?.belongsTo(current) == true
}
