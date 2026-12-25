@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.media.cache

import com.zxhhyj.music.data.local.database.AppDatabase
import com.zxhhyj.storm.ExperimentalStormApi

/**
 * 旧版鸿蒙本地索引把整张内嵌封面 base64 存进 `media_item.artwork_key`。
 * 启动前只做一条 SQL 丢弃这段大值，随后由本地库后台重扫重新落成短文件路径（见 LocalMediaLibrary.persistCover）。
 * 避免每次冷启动读回数 MB 字符串。
 */
suspend fun clearLegacyEmbeddedLocalArtwork(): Int =
    AppDatabase.provider.withDatabase { db ->
        db.execSQL(
            "UPDATE media_item SET artwork_key = NULL " +
                "WHERE source_id = 'local' AND artwork_key LIKE 'data:image/%'",
        ).toInt()
    }
