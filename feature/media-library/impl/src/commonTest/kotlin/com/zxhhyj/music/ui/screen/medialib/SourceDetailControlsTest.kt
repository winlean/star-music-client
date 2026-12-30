package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.source_action_sync
import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.music.ui.feature.MediaSourceActionKind
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceDetailControlsTest {
    private val cloud = MediaSource("account-a", "star-music-cloud", "Cloud")
    private fun action(source: MediaSource, kind: MediaSourceActionKind) = MediaSourceAction(
        id = kind.name,
        kind = kind,
        providerType = source.providerType,
        title = Res.string.source_action_sync,
        icon = Res.drawable.ic_material_refresh,
        subtitle = { "" },
    )
    private val entries = listOf(
        action(LocalMediaSource, MediaSourceActionKind.LocalScan),
        action(LocalMediaSource, MediaSourceActionKind.LocalFiles),
        action(cloud, MediaSourceActionKind.StarMusicCloud),
    )

    @Test
    fun totalDurationUsesSecondsFromTheCatalogAndIgnoresUnknownLengths() {
        fun track(key: String, ms: Long?) = MediaItem(
            ref = MediaItemRef(cloud.id, key),
            name = key,
            audio = AudioMetadata(durationMs = ms),
        ).toSongBean()
        val known = track("a", 240_000L)
        val songs = List(1_153) { known } + listOf(track("b", null), track("c", -1_000L))
        assertEquals(276_720_000L, libraryDurationMillis(songs))
    }

    @Test
    fun onlyLocalPickerActionsAreShownAsImports() {
        val controls = SourceDetailControls(LocalMediaSource, entries, false, false, false)
        assertEquals(listOf(MediaSourceActionKind.LocalFiles), controls.imports.map { it.kind })
        val remote = SourceDetailControls(cloud, entries, false, false, false)
        assertTrue(remote.imports.isEmpty())
        assertFalse(SourceDetailControls(cloud, entries.take(2), false, false, false).canStartScan)
    }

    @Test
    fun disabledSourceCannotStartScansOrImports() {
        for (source in listOf(LocalMediaSource, cloud)) {
            val controls = SourceDetailControls(source.copy(enabled = false), entries, false, false, false)
            assertFalse(controls.canStartScan)
            assertFalse(controls.showImports)
            assertFalse(controls.busy)
        }
    }

    @Test
    fun importOnlyPlatformDoesNotOfferScan() {
        val actions = listOf(action(LocalMediaSource, MediaSourceActionKind.LocalDirectory), entries.last())
        val controls = SourceDetailControls(LocalMediaSource, actions, false, false, false)
        assertTrue(controls.showImports)
        assertFalse(controls.canScan)
        assertFalse(controls.canStartScan)
    }

    @Test
    fun importingBlocksLocalScanButDoesNotChangeCloudCapabilities() {
        val local = SourceDetailControls(LocalMediaSource, entries, false, true, false)
        assertTrue(local.showImports)
        assertTrue(local.busy)
        assertFalse(local.canStartScan)
        val remote = SourceDetailControls(cloud, entries, false, true, false)
        assertTrue(remote.canStartScan)
        assertFalse(remote.showImports)
        assertFalse(remote.busy)
    }

    @Test
    fun scanAndEnablementChangesBothBlockRepeatedActions() {
        for (source in listOf(LocalMediaSource, cloud)) {
            assertTrue(SourceDetailControls(source, entries, false, false, false).canStartScan)
            assertFalse(SourceDetailControls(source, entries, true, false, false).canStartScan)
            assertFalse(SourceDetailControls(source, entries, false, false, true).canStartScan)
        }
    }
}
