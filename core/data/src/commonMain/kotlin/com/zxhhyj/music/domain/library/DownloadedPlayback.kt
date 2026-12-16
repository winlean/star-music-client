package com.zxhhyj.music.domain.library

import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.PlaybackSource

/**
 * 本机下载副本所属的云来源身份。
 *
 * 优先使用已在线验证的会话；断网冷启动时退回 Storm 中恢复出的 `storedSession`，
 * 因此离线仍能确认「这些文件属于哪个账号」，但不会跳过账号归属校验。
 */
fun currentDownloadSourceId(): String? {
    val user = StarMusicAuthRepository.user
    val server = StarMusicAuthRepository.sessionServerUrl
    if (user != null && server != null) return starMusicCloudSourceId(user.sub, server)
    val stored = StarMusicAuthRepository.storedSession ?: return null
    return starMusicCloudSourceId(stored.user.id, stored.serverUrl)
}

/**
 * 在 Provider 与在线账号校验之前解析显式下载副本。
 *
 * 只接受当前持久化账号自己的来源，且要求登记存在、文件仍在；云端歌曲被删除或离线时仍可播放。
 */
fun resolveDownloadedPlayback(
    ref: MediaItemRef,
    identity: String? = currentDownloadSourceId(),
    playable: (String, String) -> DownloadedTrack? = { sourceId, itemKey ->
        DownloadedTrackRegistry.playableFor(sourceId, itemKey)
    },
): PlaybackSource? {
    if (identity.isNullOrBlank()) return null
    if (ref.sourceId != identity) return null
    val track = playable(ref.sourceId, ref.itemKey) ?: return null
    if (!track.belongsTo(ref.sourceId)) return null
    return PlaybackSource(
        uri = track.location,
        sourceId = ref.sourceId,
        itemKey = ref.itemKey,
        cacheKey = "${ref.sourceId}:${ref.itemKey}",
        expiresAtEpochMs = null,
    )
}
