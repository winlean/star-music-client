package com.zxhhyj.music.app.startup

import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.music.domain.model.playlist.PlayMemoryBean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PlaybackMemoryTest {
    private val local = MediaItemRef("local", "/music/a.flac")
    private val remote = MediaItemRef("remote-1", local.itemKey)
    private val absent = MediaItemRef("remote-1", "/music/missing.flac")

    @Test
    fun stableRefsSurviveReorderingAndKeepDuplicateOccurrences() {
        val memory = PlayMemoryBean(index = 3, songRefs = listOf(absent, local, remote, local))
        val catalog = listOf(remote to song(remote), local to song(local)).toMap()
        val restored = assertNotNull(memory.restoreQueue(catalog::get))
        assertEquals(listOf(local, remote, local), restored.queueRefs)
        assertEquals(2, restored.index)
        assertEquals(memory.copy(index = 1), restored.withSelection(0))
        assertEquals(memory, restored.withSelection(2))
    }

    @Test
    fun unavailableRefsAreNotInstalledButRemainInSavedMemory() {
        val refs = listOf(local, absent, remote)
        val memory = PlayMemoryBean(index = 1, songRefs = refs)
        val complete = assertNotNull(memory.restoreQueue { ref -> if (ref == absent) null else song(ref) })
        assertEquals(listOf(local, remote), complete.queueRefs)
        assertEquals(1, complete.index)
        assertEquals(refs, complete.withSelection(0).songRefs)
        val partial = assertNotNull(memory.restoreQueue { ref -> if (ref == local) song(ref) else null })
        assertEquals(0, partial.index)
        assertNull(memory.restoreQueue { null })
    }

    private fun song(ref: MediaItemRef) = MediaItem(ref, name = ref.itemKey).toSongBean()
}
