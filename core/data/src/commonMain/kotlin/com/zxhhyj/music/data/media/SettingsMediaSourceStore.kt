package com.zxhhyj.music.data.media

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.zxhhyj.music.data.settings.mutableSettingStateOf
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.data.media.MediaSourceStore
import com.zxhhyj.music.platform.platformLocalStoreCapabilities

/** 应用侧的媒体源配置存储，本地源作为默认项补齐。 */
object SettingsMediaSourceStore : MediaSourceStore {

    private var sources by mutableSettingStateOf(
        key = "media_sources_v1",
        initialValue = listOf(LocalMediaSource),
    )

    override fun load(): List<MediaSource> {
        val hasLocalStore = platformLocalStoreCapabilities.isNotEmpty()
        val stored = sources
        val loaded = stored.filterNot {
            it.providerType == StarMusicCloudProvider.TYPE ||
                (!hasLocalStore && it.id == LOCAL_MEDIA_SOURCE_ID)
        }
        if (loaded != stored) sources = loaded
        return if (hasLocalStore && loaded.none { it.id == LOCAL_MEDIA_SOURCE_ID }) {
            listOf(LocalMediaSource) + loaded
        } else {
            loaded
        }
    }

    override fun save(sources: List<MediaSource>) {
        // Account-bound sources are installed only after the session is validated.
        this.sources = sources.filterNot {
            it.providerType == StarMusicCloudProvider.TYPE
        }
    }
}
