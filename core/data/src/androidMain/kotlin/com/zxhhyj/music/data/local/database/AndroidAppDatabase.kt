package com.zxhhyj.music.data.local.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.zxhhyj.music.platform.AndroidPlatform
import com.zxhhyj.storm.AndroidXSQLiteConnection
import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import java.io.File

/** 统一数据库放在应用私有目录。 / Unified database in the app's private files directory. */
actual fun appDatabasePath(): String =
    File(AndroidPlatform.application.filesDir, "star_music_v1.db").absolutePath

actual suspend fun openAppDatabaseConnection(): SQLiteConnection =
    AndroidXSQLiteConnection(BundledSQLiteDriver().open(fileName = appDatabasePath()))
