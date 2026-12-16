package com.zxhhyj.music.data.library

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.storm.AndroidXSQLiteConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 可观察仓库测试：加载门、异步落盘、写失败不回滚内存状态。
 * Observable repository tests: load gate, async persistence and failure isolation.
 */
@kotlin.test.Ignore("Needs an Android runtime: androidx.sqlite.bundled ships its native driver only as an Android .so.")
class LibraryDataRepositoryTest {

    private fun tempDbFile(): File =
        File.createTempFile("star-music-library-repo-", ".db").apply { delete() }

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
        coverUrl = null,
        albumName = "Album",
        artistName = "Artist",
        duration = 60_000L,
        data = path,
        dateModified = 2L,
        songName = path.substringAfterLast('/'),
        size = 512L,
        id = null,
        bitrate = 128,
        samplingRate = 44_100,
        lyric = null,
        channels = 2,
        encoder = null,
        genre = null,
        bitDepth = null,
        sourceId = null,
    )

    private fun newRepository(store: LibraryStore): Pair<LibraryDataRepository, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return LibraryDataRepository(store = store, scope = scope) to scope
    }

    @Test
    fun loadExposesPersistedSnapshotThroughObservableState() = runBlocking {
        val file = tempDbFile()
        val store = openStore(file)
        val snapshot = LibrarySnapshot(
            playlists = listOf(PlayListBean("uuid-1", "Mix", listOf("/m/2.flac", "/m/1.flac"))),
            hiddenSongs = listOf(song("/music/hidden.flac")),
        )
        try {
            store.initialize()
            store.savePlaylists(snapshot.playlists)
            store.saveHiddenSongs(snapshot.hiddenSongs)

            val (repository, scope) = newRepository(store)
            try {
                assertFalse(repository.isLoaded, "repository must not report loaded before ensureLoaded()")
                repository.ensureLoaded()

                assertTrue(repository.isLoaded)
                assertEquals(snapshot.playlists, repository.playList)
                assertEquals(snapshot.hiddenSongs, repository.hiddenSongs)
            } finally {
                repository.close()
                scope.cancel()
            }
        } finally {
            removeDb(file)
        }
    }

    @Test
    fun updatePersistsAsynchronouslyAndSurvivesReopen() = runBlocking {
        val file = tempDbFile()
        val store = openStore(file)
        val (repository, scope) = newRepository(store)
        try {
            repository.ensureLoaded()
            val playlists = listOf(
                PlayListBean("uuid-b", "B", listOf("/m/b/2.flac", "/m/b/1.flac")),
                PlayListBean("uuid-a", "A", emptyList()),
            )
            repository.updatePlaylists(playlists)
            assertEquals(playlists, repository.playList, "in-memory state must update before the write finishes")

            repository.flush()
            repository.close()
            scope.cancel()

            val reader = openStore(file)
            try {
                reader.initialize()
                assertEquals(playlists, reader.load().playlists)
            } finally {
                reader.close()
            }
        } finally {
            removeDb(file)
        }
    }

    @Test
    fun failedWriteKeepsInMemoryState() = runBlocking {
        val failingStore = ThrowingSaveStore()
        val (repository, scope) = newRepository(failingStore)
        try {
            repository.ensureLoaded()
            val hiddenSongs = listOf(song("/music/hidden.flac"))
            repository.updateHiddenSongs(hiddenSongs)

            repository.flush()

            assertEquals(hiddenSongs, repository.hiddenSongs, "a failed write must not roll back the in-memory state")
            assertTrue(failingStore.saveHiddenSongsCalls > 0, "the writer must have attempted the save")
        } finally {
            repository.close()
            scope.cancel()
        }
    }

    /** 保存永久失败的存储，用来验证「写失败不回滚内存状态」。 / Store whose saves always fail. */
    private class ThrowingSaveStore : LibraryStore {
        var saveHiddenSongsCalls: Int = 0

        override suspend fun initialize() = Unit
        override suspend fun load(): LibrarySnapshot = LibrarySnapshot()
        override suspend fun savePlaylists(playlists: List<PlayListBean>) = Unit
        override suspend fun saveHiddenSongs(songs: List<SongBean>) {
            saveHiddenSongsCalls++
            error("simulated write failure")
        }
        override suspend fun close() = Unit
    }
}
