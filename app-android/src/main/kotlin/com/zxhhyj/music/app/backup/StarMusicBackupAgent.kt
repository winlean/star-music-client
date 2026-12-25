package com.zxhhyj.music.app.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.ParcelFileDescriptor
import android.util.Log
import com.zxhhyj.music.data.local.database.APP_DATABASE_FILE_NAME
import com.zxhhyj.music.data.local.database.BACKUP_DIR_NAME
import com.zxhhyj.music.data.local.database.exportAndroidBackupSnapshot
import com.zxhhyj.music.data.local.database.installPendingAndroidBackupRestore
import java.io.File
import kotlinx.coroutines.runBlocking

/**
 * Android Auto Backup / D2D 迁移代理：
 * - 备份时导出不含设备绑定凭据与短期缓存的单文件 SQLite 快照到 `filesDir/backup/`，结束后立即清理暂存目录；
 * - 恢复完成后幂等推进快照替换（若 `MainApplication.onCreate()` 尚未先行完成）。
 */
class StarMusicBackupAgent : BackupAgent() {

    // Manifest 声明了 fullBackupOnly="true"，系统只调用 onFullBackup / onRestoreFinished。
    override fun onBackup(
        oldState: ParcelFileDescriptor?,
        data: BackupDataOutput?,
        newState: ParcelFileDescriptor?,
    ) = Unit

    override fun onRestore(
        data: BackupDataInput?,
        appVersionCode: Int,
        newState: ParcelFileDescriptor?,
    ) = Unit

    override fun onFullBackup(data: FullBackupDataOutput?) {
        val backupDir = File(filesDir, BACKUP_DIR_NAME)
        val snapshot = File(backupDir, APP_DATABASE_FILE_NAME)
        try {
            backupDir.deleteRecursively()
            val exported = runBlocking { exportAndroidBackupSnapshot(snapshot) }
            if (exported) {
                super.onFullBackup(data)
            } else {
                Log.i(TAG, "No database file present; skipping backup snapshot.")
            }
        } finally {
            backupDir.deleteRecursively()
        }
    }

    override fun onRestoreFinished() {
        super.onRestoreFinished()
        runCatching {
            val installed = installPendingAndroidBackupRestore(filesDir)
            Log.i(TAG, "onRestoreFinished: installed=$installed")
        }.onFailure { error ->
            Log.e(TAG, "Failed to install restored backup database", error)
        }
    }

    private companion object {
        const val TAG = "StarMusicBackup"
    }
}
