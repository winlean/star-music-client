package com.zxhhyj.music.data.media.index

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.storm.AndroidXSQLiteConnection
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@kotlin.test.Ignore("Needs an Android runtime: androidx.sqlite.bundled ships its native driver only as an Android .so.")
class StormMediaIndexTest {

    @Test
    fun localSnapshotRoundTrip() {
        runBlocking {
            val embeddedLyrics = "[00:01.20]第一行 \"quoted\"\r\n[00:03.40]Second line\n"
            val extraJson = JsonObject(
                mapOf("starMusic.embeddedLyrics" to JsonPrimitive(embeddedLyrics))
            ).toString()
            val databaseFile = File.createTempFile("star-music-index-", ".db").apply { delete() }
            val index = StormMediaIndex {
                AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = databaseFile.absolutePath))
            }
            try {
                index.initialize()
                index.replaceSourceSnapshot(
                    LOCAL_MEDIA_SOURCE_ID,
                    listOf(
                        MediaItem(
                            ref = MediaItemRef(LOCAL_MEDIA_SOURCE_ID, "/music/a.flac"),
                            parentKey = "/music",
                            name = "A",
                            audio = AudioMetadata(
                                title = "A",
                                artist = "Artist",
                                album = "Album",
                                durationMs = 123_000L,
                            ),
                            sizeBytes = 42L,
                            extraJson = extraJson,
                        )
                    )
                )
                index.upsertSourceState(
                    MediaSourceState(
                        sourceId = LOCAL_MEDIA_SOURCE_ID,
                        status = "READY",
                    )
                )

                assertEquals(1L, index.countItems(LOCAL_MEDIA_SOURCE_ID))
                val item = index.listItems(LOCAL_MEDIA_SOURCE_ID).single()
                assertEquals("Artist", item.audio?.artist)
                assertEquals(123_000L, item.audio?.durationMs)
                assertEquals(LOCAL_MEDIA_SOURCE_ID, item.ref.sourceId)
                assertEquals("/music/a.flac", item.ref.itemKey)
                assertEquals(extraJson, item.extraJson)
                assertEquals(embeddedLyrics, item.toSongBean().lyric)
                assertEquals(LOCAL_MEDIA_SOURCE_ID, item.toSongBean().sourceId)
                assertNotNull(index.sourceState(LOCAL_MEDIA_SOURCE_ID))
            } finally {
                index.close()
                databaseFile.delete()
            }
        }
    }
}
