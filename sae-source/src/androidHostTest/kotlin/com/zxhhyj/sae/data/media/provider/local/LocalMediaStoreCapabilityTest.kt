package com.zxhhyj.sae.data.media.provider.local

import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.platform.LocalStoreProfiles
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 本地来源能力必须来自 store 的真实声明；文件库不得被当成系统媒体库。 */
class LocalMediaStoreCapabilityTest {

    private class FakeStore(
        override val capabilities: Set<LocalStoreCapability>,
        private val items: List<MediaItem> = emptyList(),
        private val playbackUri: (String) -> String? = { "file://$it" },
    ) : LocalMediaStore {
        override suspend fun scan(): List<MediaItem> = items
        override suspend fun read(itemKey: String): MediaItem? = items.firstOrNull { it.ref.itemKey == itemKey }
        override suspend fun importFiles(paths: List<String>): List<MediaItem> = items
        override suspend fun addDirectoryRoots(paths: List<String>) = com.zxhhyj.sae.platform.MediaImportRollback { }
        override fun parentKey(itemKey: String): String? = null
        override suspend fun resolvePlaybackUri(itemKey: String): String? = playbackUri(itemKey)
    }

    private val item = MediaItem(
        ref = MediaItemRef(LocalMediaSourceId, "song.flac"),
        name = "song.flac",
        kind = MediaItemKind.AUDIO,
    )

    private fun descriptorOf(store: LocalMediaStore) = LocalMediaSourceProviderFactory(store).descriptor

    @Test
    fun systemLibraryDeclaresScanAndFileOperations() {
        val store = FakeStore(
            setOf(
                LocalStoreCapability.SYSTEM_LIBRARY,
                LocalStoreCapability.SCAN,
                LocalStoreCapability.READ_TEXT,
                LocalStoreCapability.DELETE,
                LocalStoreCapability.PLAYBACK_URI,
            ),
            items = listOf(item),
        )
        val descriptor = descriptorOf(store)
        assertEquals(listOf("local.scan"), descriptor.actions.map { it.id })
        assertTrue(MediaCapability.BROWSE in descriptor.capabilities)
        assertTrue(MediaCapability.PLAY in descriptor.capabilities)
        assertTrue(MediaCapability.READ_TEXT in descriptor.capabilities)
        assertTrue(MediaCapability.DELETE in descriptor.capabilities)
    }

    @Test
    fun knownPathOnlySourceHasNoBrowseAndNoActions() {
        val store = FakeStore(setOf(LocalStoreCapability.PLAYBACK_URI), items = listOf(item))
        val descriptor = descriptorOf(store)
        assertTrue(descriptor.actions.isEmpty())
        assertTrue(MediaCapability.BROWSE !in descriptor.capabilities)
        assertTrue(MediaCapability.PLAY in descriptor.capabilities)
    }

    @Test
    fun unsupportedStoreOperationsAreRejectedBeforeTheyRun() = runBlocking {
        val store = FakeStore(setOf(LocalStoreCapability.PLAYBACK_URI), items = listOf(item))
        val provider = LocalMediaSourceProviderFactory(store).create()
        val source = MediaSource(id = LocalMediaSourceId, providerType = LocalMediaSourceProvider.TYPE, displayName = "Local")
        val readText = provider.readText(source, MediaItemRef(LocalMediaSourceId, "song.flac"))
        assertIs<ProviderResult.Failure>(readText)
        assertEquals(ProviderErrorCode.UNSUPPORTED, readText.error.code)
        val delete = provider.delete(source, MediaItemRef(LocalMediaSourceId, "song.flac"))
        assertIs<ProviderResult.Failure>(delete)
        assertEquals(ProviderErrorCode.UNSUPPORTED, delete.error.code)
    }

    /** 鸿蒙引用用户授权的原文件（不复制），因此可浏览、可导入，但没有删除与外部歌词。 */
    @Test
    fun harmonyReferencesPickedFilesSoItBrowsesAndImportsWithoutOwningThem() {
        val descriptor = descriptorOf(FakeStore(LocalStoreProfiles.harmony, listOf(item)))
        assertEquals(listOf("local.scan", "local.files", "local.directory"), descriptor.actions.map { it.id })
        assertTrue(MediaCapability.BROWSE in descriptor.capabilities)
        assertTrue(MediaCapability.READ_TEXT !in descriptor.capabilities)
        assertTrue(MediaCapability.DELETE !in descriptor.capabilities)
    }

    @Test
    fun actualProfilesMatchDescriptorAndRemainLazy() {
        val profiles = listOf(
            LocalStoreProfiles.android to listOf("local.scan", "local.files", "local.directory"),
            LocalStoreProfiles.harmony to listOf("local.scan", "local.files", "local.directory"),
        )
        for ((profile, actions) in profiles) {
            val factory = LocalMediaSourceProviderFactory(profile) { error("Reading descriptors must not create a store") }
            assertEquals(actions, factory.descriptor.actions.map { it.id })
        }
        // 已声明的能力必须与工厂创建时的 store 一致。 / Declared capabilities must match the created store.
        assertFailsWith<IllegalArgumentException> {
            LocalMediaSourceProviderFactory(LocalStoreProfiles.android) {
                FakeStore(setOf(LocalStoreCapability.SCAN, LocalStoreCapability.PLAYBACK_URI))
            }.create()
        }
    }

    @Test
    fun browsingLocalSourceRebindsSourceAndDoesNotPretendToBeRemoteCache() = runBlocking {
        val store = FakeStore(LocalStoreProfiles.harmony, listOf(item))
        val provider = LocalMediaSourceProviderFactory(store).create()
        val source = MediaSource(id = "saved-local", providerType = LocalMediaSourceProvider.TYPE, displayName = "Local")
        val page = assertIs<ProviderResult.Success<com.zxhhyj.sae.data.media.provider.MediaPage>>(
            provider.browse(source, null, null),
        ).value
        assertEquals(MediaItemRef(source.id, item.ref.itemKey), page.items.single().ref)
        val resolved = assertIs<ProviderResult.Success<com.zxhhyj.sae.domain.model.media.PlaybackSource>>(
            provider.resolvePlayback(source, page.items.single().ref),
        ).value
        assertNull(resolved.sourceId)
        assertNull(resolved.itemKey)
        assertEquals(item.ref.itemKey, resolved.reopenUri)

        val knownOnly = LocalMediaSourceProviderFactory(
            FakeStore(setOf(LocalStoreCapability.PLAYBACK_URI)),
        ).create()
        val rejected = assertIs<ProviderResult.Failure>(knownOnly.browse(source, null, null))
        assertEquals(ProviderErrorCode.UNSUPPORTED, rejected.error.code)
    }

    @Test
    fun unavailablePlaybackUriIsReportedWithoutThePrivateItemKey() = runBlocking {
        val provider = LocalMediaSourceProviderFactory(
            FakeStore(setOf(LocalStoreCapability.PLAYBACK_URI), playbackUri = { null }),
        ).create()
        val source = MediaSource(id = LocalMediaSourceId, providerType = LocalMediaSourceProvider.TYPE, displayName = "Local")
        val ref = MediaItemRef(source.id, "file://private/song.flac")
        val result = assertIs<ProviderResult.Failure>(provider.resolvePlayback(source, ref))
        assertEquals(ProviderErrorCode.LOCAL_FILE_UNAVAILABLE, result.error.code)
        assertTrue(ref.itemKey !in result.error.message)
    }

    @Test
    fun unsupportedAudioSuffixIsRejectedBeforeRequestingPlaybackUri() = runBlocking {
        var requested = false
        val provider = LocalMediaSourceProviderFactory(
            FakeStore(
                setOf(LocalStoreCapability.PLAYBACK_URI),
                playbackUri = {
                    requested = true
                    "file://$it"
                },
            ),
        ).create()
        val source = MediaSource(
            id = LocalMediaSourceId,
            providerType = LocalMediaSourceProvider.TYPE,
            displayName = "Local",
        )
        val result = assertIs<ProviderResult.Failure>(
            provider.resolvePlayback(source, MediaItemRef(source.id, "file://private/song.wma")),
        )
        assertEquals(ProviderErrorCode.UNSUPPORTED, result.error.code)
        assertTrue(!requested)
    }

    private companion object {
        const val LocalMediaSourceId = "local"
    }
}
