package com.zxhhyj.sae.data.media.cache

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource

/** 启动时挑选「已缓存但仍是文件名占位」条目的规则。 / Rules for picking cached items that still show placeholders at startup. */
class PlaybackCacheFilesTest {

    private val source = MediaSource(id = "remote-1", providerType = "remote", displayName = "Remote")

    private fun audioItem(itemKey: String, name: String, title: String?): MediaItem = MediaItem(
        ref = MediaItemRef(source.id, itemKey),
        name = name,
        kind = MediaItemKind.AUDIO,
        audio = title?.let { AudioMetadata(title = it) },
    )

    private fun cached(vararg items: MediaItem): Map<String, String> = items.associate { item ->
        playbackCacheKey(item.ref.sourceId, item.ref.itemKey) to "/cache/${playbackCacheKey(item.ref.sourceId, item.ref.itemKey)}.flac"
    }

    @Test
    fun picksPlaceholderItemsAndSkipsRealTitlesAndFolders() {
        val placeholder = audioItem("a", "Track 01.flac", "Track 01.flac")
        val noAudio = audioItem("b", "Track 02.flac", null)
        val real = audioItem("c", "Track 03.flac", "Real Title")
        val folder = MediaItem(ref = MediaItemRef(source.id, "d"), name = "Album", kind = MediaItemKind.FOLDER)

        val candidates = cachedMediaFileCandidates(
            sources = listOf(source, LocalMediaSource),
            itemsForSource = { listOf(placeholder, noAudio, real, folder) },
            cachedFiles = cached(placeholder, noAudio, real, folder),
        )

        assertEquals(setOf("a", "b"), candidates.map { it.itemKey }.toSet())
        assertTrue(candidates.all { it.sourceId == source.id })
        assertEquals("/cache/${playbackCacheKey(source.id, "a")}.flac", candidates.first { it.itemKey == "a" }.filePath)
    }

    @Test
    fun skipsItemsWithoutCachedFileAndLocalSource() {
        val cachedItem = audioItem("a", "Track 01.flac", null)
        val notCached = audioItem("b", "Track 02.flac", null)
        val localItem = MediaItem(ref = MediaItemRef(LOCAL_MEDIA_SOURCE_ID, "c"), name = "Track 03.flac")

        val candidates = cachedMediaFileCandidates(
            sources = listOf(source, LocalMediaSource),
            itemsForSource = { listOf(cachedItem, notCached) },
            cachedFiles = cached(cachedItem, notCached).filterKeys {
                it != playbackCacheKey(source.id, "b")
            } + mapOf(playbackCacheKey(LOCAL_MEDIA_SOURCE_ID, "c") to "/cache/local.flac"),
        )

        assertEquals(listOf("a"), candidates.map { it.itemKey })
        // 本地来源从不参与回填。 / The local source never participates in the backfill.
        assertTrue(candidates.none { it.sourceId == LOCAL_MEDIA_SOURCE_ID })
        assertEquals(1, candidates.size, "local item must be skipped: ${localItem.ref}")
    }
}
