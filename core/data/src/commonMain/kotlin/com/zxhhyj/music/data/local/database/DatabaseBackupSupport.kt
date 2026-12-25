@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.database.ReadWriteDatabase

/** 应用统一数据库文件名（Android / OHOS）。 */
const val APP_DATABASE_FILE_NAME: String = "star_music_v1.db"

/** 系统备份暂存子目录名（位于应用私有 files 目录下）。 */
const val BACKUP_DIR_NAME: String = "backup"

/** 恢复完成后写入的标记文件；首次开库时据此清理设备绑定的加密凭据与临时缓存。 */
const val BACKUP_RESTORE_MARKER_NAME: String = ".backup_restored"

/**
 * 不应跨设备备份/恢复的 kv_store 分区：
 * - `star_music_auth_v1` 使用不可导出的硬件 Keystore/HUKS 密钥加密，恢复到新设备无法解密并会阻塞重新登录；
 * - `app_cache_v1` 仅存放短期校验缓存，可按需重新拉取。
 */
val BACKUP_EXCLUDED_KV_STORES: List<String> = listOf("star_music_auth_v1", "app_cache_v1")

/** 删除不应随备份迁移的 kv_store 分区。 */
suspend fun sanitizeBackupDatabase(db: ReadWriteDatabase) {
    val placeholders = BACKUP_EXCLUDED_KV_STORES.joinToString(", ") { "?" }
    db.execSQL(
        "DELETE FROM kv_store WHERE store_name IN ($placeholders)",
        BACKUP_EXCLUDED_KV_STORES,
    )
}

/** 若检测到恢复标记，则在首次读库前清理设备绑定凭据并移除标记。 */
internal expect suspend fun cleanRestoredBackupIfNeeded(db: ReadWriteDatabase)
