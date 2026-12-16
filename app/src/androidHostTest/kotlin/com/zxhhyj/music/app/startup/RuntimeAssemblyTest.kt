package com.zxhhyj.music.app.startup

import com.zxhhyj.music.platform.platformLocalStoreCapabilities
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.platform.LocalStoreProfiles
import kotlin.test.Test
import kotlin.test.assertEquals

/** 运行清单直接声明播放后端、媒体源与启动顺序，装配阶段不创建任何后端。 / The runtime plan declares the player, media sources, and startup order without creating any backend at assembly time. */
class RuntimeAssemblyTest {

    @Test
    fun platformsShareMediaFactoriesButCanAddIndependentStartupTasks() {
        val base = createRuntimePlan(createPlayer = { error("Assembly must not create the player") })
        val withForeground = createRuntimePlan(
            createPlayer = { error("Assembly must not create the player") },
            extraStartup = listOf(RuntimeStartup("test.foreground", StartupOrder.PlaybackListeners) {}),
        )

        // 三端统一：本地 + Navidrome（原生专属）+ Star Music 云曲库，不再按平台分流账号体系。
        assertEquals(
            listOf(LocalMediaSource.providerType, "navidrome", "star-music-cloud"),
            base.mediaSources.map { it.type },
        )
        assertEquals(platformLocalStoreCapabilities, base.mediaSources.first().descriptor.localCapabilities)
        assertEquals(LocalStoreProfiles.android, platformLocalStoreCapabilities)

        val coreSteps = listOf("settings", "library", "media-index", "auth", "playback", "playback.memory.observe")
        assertEquals(coreSteps, base.startup.map { it.id })
        assertEquals(
            coreSteps.toMutableList().apply { add(4, "test.foreground") },
            withForeground.startup.map { it.id },
        )
    }
}
