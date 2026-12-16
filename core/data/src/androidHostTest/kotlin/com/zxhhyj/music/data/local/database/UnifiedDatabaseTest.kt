package com.zxhhyj.music.data.local.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.music.data.library.StormLibraryStore
import com.zxhhyj.music.data.local.kv.StormKeyValueStore
import com.zxhhyj.music.data.media.index.StormMediaIndex
import com.zxhhyj.music.data.stats.StormPlaybackStatsStore
import com.zxhhyj.music.data.stats.trimTo
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.storm.AndroidXSQLiteConnection
import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class UnifiedDatabaseTest {
    private fun tempDbFile(prefix: String): File =
        File.createTempFile("star-music-$prefix-", ".db").apply { delete() }

    private fun removeDb(file: File) {
        file.delete()
        File("${file.absolutePath}-journal").delete()
        File("${file.absolutePath}-wal").delete()
        File("${file.absolutePath}-shm").delete()
    }

    private fun connect(file: File): SQLiteConnection =
        AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = file.absolutePath))

    private fun mediaItem(path: String, sourceId: String = "local"): MediaItem = MediaItem(
        ref = MediaItemRef(sourceId, path),
        parentKey = "/music",
        name = path.substringAfterLast('/'),
        kind = MediaItemKind.AUDIO,
    )

    private fun playbackRecord(
        songKey: String,
        listenedMs: Long = 1_000L,
    ): PlaybackRecord = PlaybackRecord(
        songKey = songKey,
        songName = songKey,
        artistName = "Artist",
        albumName = "Album",
        coverUrl = null,
        sourceId = "local",
        data = "/music/$songKey.flac",
        year = 2026,
        month = 11,
        day = 12,
        listenedMs = listenedMs,
        completed = true,
    )

    @Test
    fun freshBaselineUsesSingleDatabaseFileAndSchemaVersionOne() = runBlocking {
        assertEquals(1, APP_DATABASE_SCHEMA_VERSION)
        val file = tempDbFile("baseline")
        val provider = SharedDatabase(openConnection = { connect(file) })
        try {
            val store = StormLibraryStore(databaseProvider = provider)
            val index = StormMediaIndex(databaseProvider = provider)
            store.initialize()
            index.initialize()

            index.replaceSourceSnapshot("local", listOf(mediaItem("/music/a.flac")))
            index.upsertSourceState(MediaSourceState("local", "ok", null, 42L, null, null))

            assertEquals(1, index.listItems(null).size)
            assertEquals("ok", index.sourceState("local")?.status)
            assertEquals(
                listOf(file.name),
                file.parentFile!!.listFiles()
                    ?.map { it.name }
                    ?.filter { it.startsWith(file.name) && it.endsWith(".db") }
                    ?.sorted()
                    .orEmpty(),
            )
        } finally {
            provider.close()
            removeDb(file)
        }
    }

    @Test
    fun keyValueStorePersistsThroughStorm() = runBlocking {
        val file = tempDbFile("kv")
        val first = SharedDatabase(openConnection = { connect(file) })
        try {
            val kv = StormKeyValueStore("test", databaseProvider = first)
            kv.preload()
            kv.putString("theme", "dark")
            kv.putLong("count", 42L)
            kv.flush()
        } finally {
            first.close()
        }

        val second = SharedDatabase(openConnection = { connect(file) })
        try {
            val kv = StormKeyValueStore("test", databaseProvider = second)
            kv.preload()
            assertEquals("dark", kv.getString("theme"))
            assertEquals(42L, kv.getLong("count", 0L))
            kv.remove("theme")
            kv.flush()
        } finally {
            second.close()
        }

        val third = SharedDatabase(openConnection = { connect(file) })
        try {
            val kv = StormKeyValueStore("test", databaseProvider = third)
            kv.preload()
            assertEquals(null, kv.getString("theme"))
            assertEquals(42L, kv.getLong("count", 0L))
        } finally {
            third.close()
            removeDb(file)
        }
    }

    @Test
    fun playbackRecordsRoundTripNewestFirst() = runBlocking {
        val file = tempDbFile("stats")
        val provider = SharedDatabase(openConnection = { connect(file) })
        try {
            val store = StormPlaybackStatsStore(provider)
            store.append(playbackRecord("a"))
            store.append(playbackRecord("b"))
            assertEquals(listOf("b", "a"), store.load().map { it.songKey })

            store.clear()
            assertEquals(emptyList(), store.load())
        } finally {
            provider.close()
            removeDb(file)
        }
    }

    @Test
    fun trimKeepsNewestRecords() = runBlocking {
        val file = tempDbFile("stats-trim")
        val provider = SharedDatabase(openConnection = { connect(file) })
        try {
            val store = StormPlaybackStatsStore(provider)
            listOf("a", "b", "c").forEach { store.append(playbackRecord(it)) }

            provider.withDatabase { it.trimTo(2) }

            assertEquals(listOf("c", "b"), store.load().map { it.songKey })
        } finally {
            provider.close()
            removeDb(file)
        }
    }

    @Test
    fun newBaselinePersistsStructuredDataAcrossRepeatedStarts() = runBlocking {
        val file = tempDbFile("restart")
        val first = SharedDatabase(openConnection = { connect(file) })
        try {
            val auth = StormKeyValueStore("star_music_auth_v1", databaseProvider = first)
            auth.preload()
            auth.putString("session", "current-session")
            auth.putString("device_id", "device-a")
            auth.flush()

            val settings = StormKeyValueStore("star_music_settings", databaseProvider = first)
            settings.preload()
            settings.putString("Theme", "dark")
            settings.flush()

            val library = StormLibraryStore(databaseProvider = first)
            library.savePlaylists(listOf(PlayListBean("p1", "Mix", listOf("local|/music/a.flac"))))
            StormPlaybackStatsStore(first).append(playbackRecord("a"))
        } finally {
            first.close()
        }

        val second = SharedDatabase(openConnection = { connect(file) })
        try {
            val auth = StormKeyValueStore("star_music_auth_v1", databaseProvider = second).also { it.preload() }
            assertEquals("current-session", auth.getString("session"))
            assertEquals("device-a", auth.getString("device_id"))

            val settings = StormKeyValueStore("star_music_settings", databaseProvider = second).also { it.preload() }
            assertEquals("dark", settings.getString("Theme"))

            val library = StormLibraryStore(databaseProvider = second)
            assertEquals(
                listOf("local|/music/a.flac"),
                library.load().playlists.first().songDataList,
            )
            assertEquals(listOf("a"), StormPlaybackStatsStore(second).load().map { it.songKey })
        } finally {
            second.close()
            removeDb(file)
        }
    }
}
