package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 切号时的混合队列处理：只移除失效账号来源的条目。
 *
 * 回归背景：旧实现发现队列里有失效来源就 `clear()` 整个播放列表，本地与 Navidrome 条目被一并清空。
 */
class CloudSwitchQueueTest {

    private fun item(sourceId: String, key: String) = MediaItem(
        ref = MediaItemRef(sourceId, key),
        name = key,
        kind = MediaItemKind.AUDIO,
    )

    @Test
    fun `prunes only obsolete cloud sources and keeps local and navidrome entries`() {
        val oldCloud = "star-music-cloud:https%3A%2F%2Fmusic.example:user-a"
        val newCloud = "star-music-cloud:https%3A%2F%2Fmusic.example:user-b"
        val queue = listOf(
            item("local", "a.mp3"),
            item(oldCloud, "t1"),
            item("navidrome", "n1"),
            item(newCloud, "t2"),
            item(oldCloud, "t1"),
            item(oldCloud, "t3"),
        )

        val pruned = queueRefsToPrune(queue, setOf(oldCloud))

        assertEquals(
            listOf(MediaItemRef(oldCloud, "t1"), MediaItemRef(oldCloud, "t3")),
            pruned,
            "同一引用只出现一次，且不触碰本地/新账号/Navidrome",
        )
        // 新账号来源与其它来源必须原样保留在队列里（t1 出现两次，移除后剩 3 条）。
        val kept = queue.map { it.ref }.filterNot { it in pruned }
        assertEquals(3, kept.size)
        assertEquals(1, kept.count { it.sourceId == "local" })
        assertEquals(1, kept.count { it.sourceId == "navidrome" })
        assertEquals(1, kept.count { it.sourceId == newCloud })
    }

    @Test
    fun `no obsolete sources means nothing is pruned`() {
        val queue = listOf(item("local", "a.mp3"), item("navidrome", "n1"))
        assertEquals(emptyList(), queueRefsToPrune(queue, emptySet()))
    }

    @Test
    fun `unregistered cloud source remnants are pruned on account switch`() {
        val staleCloud = "star-music-cloud:https%3A%2F%2Fmusic.example:user-old"
        val newCloud = "star-music-cloud:https%3A%2F%2Fmusic.example:user-b"
        val queue = listOf(
            item("local", "a.mp3"),
            item(staleCloud, "t-old"),
            item(newCloud, "t-new"),
        )

        // 已注册来源列表里没有 staleCloud（例如旧版本残留），也必须按 provider 前缀清理。
        val pruned = queueRefsToPrune(
            queue = queue,
            obsoleteSourceIds = emptySet(),
            providerType = "star-music-cloud",
            targetSourceId = newCloud,
        )

        assertEquals(listOf(MediaItemRef(staleCloud, "t-old")), pruned)
        assertEquals(listOf("local", newCloud), queue.map { it.ref.sourceId }.filterNot { ref ->
            ref == staleCloud
        })
    }
}

/** 来源级隔离：退出账号后只清理云来源，本地与 Navidrome 必须保留。 */
class CloudSourceIsolationTest {
    private fun source(id: String, type: String) = com.zxhhyj.sae.domain.model.media.MediaSource(
        id = id,
        providerType = type,
        displayName = id,
    )

    @Test
    fun `logout drops every cloud source and keeps local and navidrome sources`() {
        val local = source("local", "local")
        val navidrome = source("navidrome", "navidrome")
        val oldCloud = source("star-music-cloud:https%3A%2F%2Fmusic.example:user-a", "star-music-cloud")
        val sources = listOf(local, navidrome, oldCloud)

        val obsolete = obsoleteCloudSources(sources, target = null, providerType = "star-music-cloud")

        assertEquals(listOf(oldCloud), obsolete)
        val kept = sources.filterNot { it in obsolete }
        assertEquals(listOf(local, navidrome), kept)
    }

    @Test
    fun `switch keeps new account cloud source and marks only the old one obsolete`() {
        val oldCloud = source("star-music-cloud:https%3A%2F%2Fmusic.example:user-a", "star-music-cloud")
        val newCloud = source("star-music-cloud:https%3A%2F%2Fmusic.example:user-b", "star-music-cloud")
        val local = source("local", "local")

        val obsolete = obsoleteCloudSources(listOf(local, oldCloud, newCloud), newCloud, "star-music-cloud")

        assertEquals(listOf(oldCloud), obsolete)
    }
}
