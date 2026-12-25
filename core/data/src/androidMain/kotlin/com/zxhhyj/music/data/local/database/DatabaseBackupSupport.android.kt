@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.local.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.database.ReadWriteDatabase
import java.io.File

internal actual suspend fun cleanRestoredBackupIfNeeded(db: ReadWriteDatabase) {
    val dbFile = File(appDatabasePath())
    val marker = File(dbFile.parentFile ?: return, BACKUP_RESTORE_MARKER_NAME)
    if (!marker.exists()) return
    sanitizeBackupDatabase(db)
    marker.delete()
}

/**
 * 在共享数据库互斥锁内导出一致的单文件备份快照（通过 `VACUUM INTO` 合并 WAL/journal），
 * 随后移除设备绑定凭据与短期缓存并压缩，确保凭据密文不会进入系统备份归档。
 */
suspend fun exportAndroidBackupSnapshot(targetFile: File): Boolean =
    exportSanitizedBackupSnapshot(
        sourceFile = File(appDatabasePath()),
        targetFile = targetFile,
        provider = AppDatabase.provider,
    )

internal suspend fun exportSanitizedBackupSnapshot(
    sourceFile: File,
    targetFile: File,
    provider: DatabaseProvider,
): Boolean {
    if (!sourceFile.isFile || sourceFile.length() == 0L) return false
    targetFile.parentFile?.mkdirs()
    if (targetFile.exists()) targetFile.delete()
    val escapedTarget = targetFile.absolutePath.replace("'", "''")
    try {
        provider.withDatabase { db ->
            db.execSQL("VACUUM INTO '$escapedTarget'")
        }
    } catch (error: Throwable) {
        targetFile.delete()
        throw error
    }
    if (!targetFile.isFile || targetFile.length() == 0L) return false
    val connection = BundledSQLiteDriver().open(fileName = targetFile.absolutePath)
    try {
        val placeholders = BACKUP_EXCLUDED_KV_STORES.joinToString(", ") { "?" }
        val deleteStmt = connection.prepare(
            "DELETE FROM kv_store WHERE store_name IN ($placeholders)",
        )
        try {
            BACKUP_EXCLUDED_KV_STORES.forEachIndexed { index, store ->
                deleteStmt.bindText(index + 1, store)
            }
            deleteStmt.step()
        } finally {
            deleteStmt.close()
        }
        val vacuumStmt = connection.prepare("VACUUM")
        try {
            vacuumStmt.step()
        } finally {
            vacuumStmt.close()
        }
    } finally {
        connection.close()
    }
    return true
}

/**
 * 将系统恢复到 `filesDir/backup/star_music_v1.db` 的快照原子替换为主库文件，
 * 清理旧的 `-wal`/`-shm`/`-journal` 并写入恢复标记；操作幂等，无待恢复文件时直接返回。
 */
fun installPendingAndroidBackupRestore(filesDir: File): Boolean {
    val backupDir = File(filesDir, BACKUP_DIR_NAME)
    val restoredDb = File(backupDir, APP_DATABASE_FILE_NAME)
    if (!restoredDb.isFile || restoredDb.length() == 0L) return false

    val targetDb = File(filesDir, APP_DATABASE_FILE_NAME)
    val tempDb = File(filesDir, ".star_music_restore.tmp")
    val marker = File(filesDir, BACKUP_RESTORE_MARKER_NAME)
    return try {
        restoredDb.inputStream().use { input ->
            tempDb.outputStream().use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }
        if (!tempDb.renameTo(targetDb)) {
            if (targetDb.exists()) targetDb.delete()
            check(tempDb.renameTo(targetDb)) { "Failed to replace database with restored snapshot" }
        }
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            File(filesDir, "$APP_DATABASE_FILE_NAME$suffix").delete()
        }
        marker.writeText("1")
        backupDir.deleteRecursively()
        true
    } finally {
        tempDb.delete()
    }
}
