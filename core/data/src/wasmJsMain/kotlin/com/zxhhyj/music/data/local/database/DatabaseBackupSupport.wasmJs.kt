package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.database.ReadWriteDatabase

internal actual suspend fun cleanRestoredBackupIfNeeded(db: ReadWriteDatabase) = Unit
