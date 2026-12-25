package com.zxhhyj.music.data.local.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.music.data.library.StormLibraryStore
import com.zxhhyj.music.data.local.kv.StormKeyValueStore
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.storm.AndroidXSQLiteConnection
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseBackupSupportTest {

    private inline fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("star-music-backup-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun openDb(file: File): SharedDatabase =
        SharedDatabase(openConnection = {
            AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = file.absolutePath))
        })

    @Test
    fun exportSnapshotStripsAuthAndCacheWhileKeepingUserData() = runBlocking {
        withTempDir { dir ->
            val liveDb = File(dir, APP_DATABASE_FILE_NAME)
            val snapshot = File(dir, "$BACKUP_DIR_NAME/$APP_DATABASE_FILE_NAME")
            val provider = openDb(liveDb)
            try {
                val auth = StormKeyValueStore("star_music_auth_v1", provider).apply { preload() }
                auth.putString("session", "v1:secret-ciphertext")
                auth.flush()

                val cache = StormKeyValueStore("app_cache_v1", provider).apply { preload() }
                cache.putString("auth.validation.x", "cached")
                cache.flush()

                val settings = StormKeyValueStore("star_music_settings", provider).apply { preload() }
                settings.putString("Theme", "dark")
                settings.flush()

                StormLibraryStore(provider).savePlaylists(
                    listOf(PlayListBean("p1", "Favorites", listOf("local|/song.flac"))),
                )

                assertTrue(exportSanitizedBackupSnapshot(liveDb, snapshot, provider))
            } finally {
                provider.close()
            }

            // 原始库保持不变。
            val liveAfter = openDb(liveDb)
            try {
                val auth = StormKeyValueStore("star_music_auth_v1", liveAfter).apply { preload() }
                assertEquals("v1:secret-ciphertext", auth.getString("session"))
            } finally {
                liveAfter.close()
            }

            // 备份快照仅移除设备绑定凭据和短期缓存，业务数据完整保留。
            val restored = openDb(snapshot)
            try {
                assertNull(StormKeyValueStore("star_music_auth_v1", restored).apply { preload() }.getString("session"))
                assertNull(StormKeyValueStore("app_cache_v1", restored).apply { preload() }.getString("auth.validation.x"))
                assertEquals("dark", StormKeyValueStore("star_music_settings", restored).apply { preload() }.getString("Theme"))
                assertEquals(
                    listOf("Favorites"),
                    StormLibraryStore(restored).load().playlists.map { it.name },
                )
            } finally {
                restored.close()
            }
        }
    }

    @Test
    fun installPendingRestoreReplacesDbClearsSidecarsAndIsIdempotent() = runBlocking {
        withTempDir { dir ->
            val currentDb = File(dir, APP_DATABASE_FILE_NAME).apply { writeText("old-db") }
            val wal = File(dir, "$APP_DATABASE_FILE_NAME-wal").apply { writeText("stale-wal") }
            val shm = File(dir, "$APP_DATABASE_FILE_NAME-shm").apply { writeText("stale-shm") }
            val journal = File(dir, "$APP_DATABASE_FILE_NAME-journal").apply { writeText("stale-journal") }
            val backupDir = File(dir, BACKUP_DIR_NAME).apply { mkdirs() }
            File(backupDir, APP_DATABASE_FILE_NAME).writeText("new-db")

            assertTrue(installPendingAndroidBackupRestore(dir))
            assertEquals("new-db", currentDb.readText())
            assertFalse(wal.exists())
            assertFalse(shm.exists())
            assertFalse(journal.exists())
            assertTrue(File(dir, BACKUP_RESTORE_MARKER_NAME).exists())
            assertFalse(backupDir.exists())

            // 重复调用幂等返回 false。
            assertFalse(installPendingAndroidBackupRestore(dir))
        }
    }

    @Test
    fun restoreHookSanitizesExcludedStoresBeforePreloadAndPreservesAuthWithoutMarker() = runBlocking {
        withTempDir { dir ->
            val dbFile = File(dir, APP_DATABASE_FILE_NAME)
            val marker = File(dir, BACKUP_RESTORE_MARKER_NAME)

            val seeded = openDb(dbFile)
            try {
                StormKeyValueStore("star_music_auth_v1", seeded).apply {
                    preload()
                    putString("session", "v1:old-device-session")
                    flush()
                }
                StormKeyValueStore("app_cache_v1", seeded).apply {
                    preload()
                    putString("k", "v")
                    flush()
                }
                StormKeyValueStore("star_music_settings", seeded).apply {
                    preload()
                    putString("Theme", "light")
                    flush()
                }
            } finally {
                seeded.close()
            }

            // 无标记时正常保留凭据。
            val normal = SharedDatabase(
                openConnection = { AndroidXSQLiteConnection(BundledSQLiteDriver().open(dbFile.absolutePath)) },
                onDatabaseOpened = { db ->
                    if (marker.exists()) {
                        sanitizeBackupDatabase(db)
                        marker.delete()
                    }
                },
            )
            try {
                assertEquals(
                    "v1:old-device-session",
                    StormKeyValueStore("star_music_auth_v1", normal).apply { preload() }.getString("session"),
                )
            } finally {
                normal.close()
            }

            // 写入恢复标记后，首次开库会先清理 auth 与 cache，保留 settings 并删掉标记。
            marker.writeText("1")
            val afterRestore = SharedDatabase(
                openConnection = { AndroidXSQLiteConnection(BundledSQLiteDriver().open(dbFile.absolutePath)) },
                onDatabaseOpened = { db ->
                    if (marker.exists()) {
                        sanitizeBackupDatabase(db)
                        marker.delete()
                    }
                },
            )
            try {
                assertNull(StormKeyValueStore("star_music_auth_v1", afterRestore).apply { preload() }.getString("session"))
                assertNull(StormKeyValueStore("app_cache_v1", afterRestore).apply { preload() }.getString("k"))
                assertEquals("light", StormKeyValueStore("star_music_settings", afterRestore).apply { preload() }.getString("Theme"))
                assertFalse(marker.exists())
            } finally {
                afterRestore.close()
            }
        }
    }
}
