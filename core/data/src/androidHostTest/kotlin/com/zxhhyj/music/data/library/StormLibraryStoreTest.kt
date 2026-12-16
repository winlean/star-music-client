package com.zxhhyj.music.data.library

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.storm.AndroidXSQLiteConnection
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Storm 库存储的「往返 / 顺序 / 空状态」测试。
 * Round-trip, ordering and empty-state tests for the Storm-backed library store.
 */
@kotlin.test.Ignore("Needs an Android runtime: androidx.sqlite.bundled ships its native driver only as an Android .so.")
class StormLibraryStoreTest {

    private fun tempDbFile(): File =
        File.createTempFile("star-music-library-", ".db").apply { delete() }

    private fun removeDb(file: File) {
        file.delete()
        File("${file.absolutePath}-journal").delete()
        File("${file.absolutePath}-wal").delete()
        File("${file.absolutePath}-shm").delete()
    }

    private fun openStore(file: File): StormLibraryStore = StormLibraryStore {
        AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = file.absolutePath))
    }

    private fun song(path: String): SongBean = SongBean(
        coverUrl = "/covers/${path.replace('/', '_')}.jpg",
        albumName = "Album",
        artistName = "Artist",
        duration = 180_000L,
        data = path,
        dateModified = 1_700_000_000_000L,
        songName = path.substringAfterLast('/'),
        size = 12_345L,
        id = null,
        bitrate = 320,
        samplingRate = 44_100,
        lyric = "[00:01.00]lyric of $path",
        channels = 2,
        encoder = "flac",
        genre = "Pop",
        bitDepth = 24,
        sourceId = "local",
    )

    private suspend fun seed(store: LibraryStore, snapshot: LibrarySnapshot) {
        store.savePlaylists(snapshot.playlists)
        store.saveHiddenSongs(snapshot.hiddenSongs)
    }

    @Test
    fun emptyStoreLoadsEmptySnapshot() = runBlocking {
        val file = tempDbFile()
        val store = openStore(file)
        try {
            store.initialize()
            assertEquals(LibrarySnapshot(), store.load())
            assertTrue(store.load().isEmpty)
        } finally {
            store.close()
            removeDb(file)
        }
    }

    @Test
    fun roundTripPreservesOrderAndIdentityAcrossReopen() = runBlocking {
        val file = tempDbFile()
        val snapshot = LibrarySnapshot(
            playlists = listOf(
                PlayListBean("uuid-b", "Second", listOf("/m/b/2.flac", "/m/b/1.flac")),
                PlayListBean("uuid-a", "First", emptyList()),
                PlayListBean("uuid-c", "Third", listOf("/m/c/1.flac")),
            ),
            hiddenSongs = listOf(song("/music/x/2.flac"), song("/music/x/1.flac")),
        )

        val writer = openStore(file)
        try {
            writer.initialize()
            seed(writer, snapshot)
        } finally {
            writer.close()
        }

        val reader = openStore(file)
        try {
            reader.initialize()
            val loaded = reader.load()
            assertEquals(snapshot, loaded, "the whole snapshot must round-trip unchanged")
            assertEquals(
                listOf("uuid-b", "uuid-a", "uuid-c"),
                loaded.playlists.map { it.uuid },
                "playlist order comes from the position column",
            )
            assertEquals(
                listOf("/m/b/2.flac", "/m/b/1.flac"),
                loaded.playlists.first().songDataList,
                "song order inside a playlist must be preserved",
            )
            assertEquals(
                listOf("/music/x/2.flac", "/music/x/1.flac"),
                loaded.hiddenSongs.map { it.data },
                "hidden-song order must be preserved",
            )
        } finally {
            reader.close()
            removeDb(file)
        }
    }

    @Test
    fun repeatedDomainWritesReplaceInsteadOfAppend() = runBlocking {
        val file = tempDbFile()
        val store = openStore(file)
        try {
            store.initialize()
            val first = PlayListBean("uuid-1", "First", listOf("/m/1.flac"))
            val second = PlayListBean("uuid-2", "Second", listOf("/m/2.flac"))
            store.savePlaylists(listOf(first, second))
            store.savePlaylists(listOf(second))
            assertEquals(listOf(second), store.load().playlists)

            store.saveHiddenSongs(listOf(song("/x/1.flac")))
            store.saveHiddenSongs(emptyList())
            assertEquals(emptyList(), store.load().hiddenSongs)

            // 清空所有域后必须回到空快照，而不是保留旧行。 / Clearing every domain returns an empty snapshot.
            store.savePlaylists(emptyList())
            assertTrue(store.load().isEmpty)
        } finally {
            store.close()
            removeDb(file)
        }
    }
}
