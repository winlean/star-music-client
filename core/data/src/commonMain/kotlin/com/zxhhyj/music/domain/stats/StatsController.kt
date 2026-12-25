package com.zxhhyj.music.domain.stats

import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.music.data.stats.PlaybackStatsRepository
import com.zxhhyj.music.domain.model.stats.PlaybackRecord

/** 播放统计的 UI 入口：记录读取与清空走 domain，UI 不直接触碰 data 仓库。 / UI entry point for playback stats. */
object StatsController {

    /** 云音乐来源 ID 前缀；与 StarMusicCloudProvider.TYPE 保持一致。 */
    private const val CLOUD_SOURCE_PREFIX = "star-music-cloud"

    /**
     * 当前账号的云音乐来源身份；未登录或缺少服务地址时为 null。
     * The current cloud source identity, or null when signed out / no server known.
     */
    fun currentCloudSourceId(): String? {
        val user = StarMusicAuthRepository.user ?: return null
        val server = StarMusicAuthRepository.sessionServerUrl ?: return null
        return starMusicCloudSourceId(user.sub, server)
    }

    /** 当前账号下可见的播放记录（含本地与其他来源）。 / Records visible to the active account (local and other sources included). */
    val records: List<PlaybackRecord>
        get() = visibleRecords(PlaybackStatsRepository.records, currentCloudSourceId())

    suspend fun ensureLoaded() = PlaybackStatsRepository.ensureLoaded()

    fun clear() = PlaybackStatsRepository.clear()

    /**
     * 过滤规则：云音乐历史只保留当前云来源（当前账号 + 当前服务地址）的记录；
     * 本地与其他来源（如 Navidrome）历史始终保留。未登录时隐藏全部云音乐历史。
     * Cloud history is scoped to the active cloud source; local/other-source history is kept.
     * When signed out, all cloud history is hidden.
     */
    fun visibleRecords(all: List<PlaybackRecord>, currentCloudSourceId: String?): List<PlaybackRecord> =
        all.filter { record ->
            val sourceId = record.sourceId ?: return@filter true
            if (!isCloudSource(sourceId)) return@filter true
            currentCloudSourceId != null && sourceId == currentCloudSourceId
        }

    fun isCloudSource(sourceId: String): Boolean = sourceId.startsWith(CLOUD_SOURCE_PREFIX)
}
