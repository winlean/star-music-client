@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.storm.AndroidXSQLiteConnection
import platform.posix.mkdir

/** 统一数据库：鸿蒙应用私有目录。 / Unified database in the HarmonyOS app's private directory. */
actual fun appDatabasePath(): String {
    val directory = "/data/storage/el2/base/files"
    mkdir(directory, 0x1FFu)
    return "$directory/star_music_v1.db"
}

actual suspend fun openAppDatabaseConnection(): SQLiteConnection =
    AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = appDatabasePath()))
