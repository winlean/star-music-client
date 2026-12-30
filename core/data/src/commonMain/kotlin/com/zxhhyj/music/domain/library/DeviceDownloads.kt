package com.zxhhyj.music.domain.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** Only a user-initiated transfer or a verified local copy can produce a song badge. */
sealed interface DeviceDownload {
    data class Saved(val track: DownloadedTrack) : DeviceDownload

    class Active internal constructor(val song: SongBean, internal val job: Job) : DeviceDownload {
        var percent by mutableStateOf<Int?>(null)
            internal set
    }
}

/** Owned by the main screen for one account. Dismissing a song menu doesn't cancel its transfer. */
class DeviceDownloads(
    private val sourceId: String,
    private val scope: CoroutineScope,
    private val onResult: suspend (TrackDownloadResult) -> Unit,
    private val transfer: suspend (SongBean, (Float?) -> Unit) -> TrackDownloadResult = ::downloadToDevice,
    private val savedCopy: (String) -> DownloadedTrack? = { DownloadedTrackRegistry.playable(it) },
) {
    private val active = mutableStateMapOf<String, DeviceDownload.Active>()

    val running: List<DeviceDownload.Active> get() = active.values.toList()

    fun owns(song: SongBean): Boolean = song.sourceId == sourceId

    fun stateOf(song: SongBean): DeviceDownload? {
        if (!owns(song)) return null
        val key = song.storageKey()
        return active[key] ?: savedCopy(key)
            ?.takeIf { it.belongsTo(sourceId) && it.itemKey == song.data }
            ?.let(DeviceDownload::Saved)
    }

    fun start(song: SongBean) {
        if (!owns(song)) return
        val key = song.storageKey()
        if (key in active || !scope.isActive) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val task = DeviceDownload.Active(song, coroutineContext.job)
            active[key] = task
            val result = try {
                transfer(song) { fraction ->
                    // The final byte still needs integrity checks and an atomic file commit.
                    task.percent = fraction?.let { (it * 100).toInt().coerceIn(0, 100) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                TrackDownloadResult.Failed(DownloadErrorCode.NETWORK)
            } finally {
                active.remove(key)
            }
            onResult(result)
        }
    }

    fun cancel(song: SongBean) {
        active[song.storageKey()]?.job?.cancel()
    }
}

private suspend fun downloadToDevice(song: SongBean, report: (Float?) -> Unit): TrackDownloadResult {
    val owner = StarMusicAuthRepository.user?.sub
    val server = StarMusicAuthRepository.sessionServerUrl
    val source = song.sourceId
    if (owner == null || server == null || source == null || source != starMusicCloudSourceId(owner, server)) {
        return TrackDownloadResult.Failed(DownloadErrorCode.DENIED)
    }
    val result = CloudTrackDownloader(mediaHttpTransport).download(
        trackId = song.data,
        sourceId = source,
        displayName = song.songName,
        mimeType = song.mimeType,
        expectedBytes = song.size,
        onProgress = report,
    )
    if (result is TrackDownloadResult.Saved) {
        DownloadedTrackRegistry.record(
            cacheKey = song.storageKey(),
            location = result.location,
            size = song.size,
            songName = song.songName,
            sourceId = source,
            itemKey = song.data,
            ownerUserId = owner,
            serverUrl = server,
            mimeType = song.mimeType,
        )
    }
    return result
}
