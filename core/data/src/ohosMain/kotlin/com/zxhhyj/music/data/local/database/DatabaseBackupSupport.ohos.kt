package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.database.ReadWriteDatabase
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal actual suspend fun cleanRestoredBackupIfNeeded(db: ReadWriteDatabase) {
    val parent = Path(appDatabasePath()).parent ?: return
    val marker = Path(parent, BACKUP_RESTORE_MARKER_NAME)
    if (!SystemFileSystem.exists(marker)) return
    sanitizeBackupDatabase(db)
    SystemFileSystem.delete(marker, mustExist = false)
}
