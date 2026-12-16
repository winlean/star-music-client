package com.zxhhyj.music.platform

/**
 * 发布前数据不迁移；缓存目录与文件名使用独立版本，旧目录/旧规则不会被扫描或复用。
 * Pre-release cache layout. Bump the version to isolate a new baseline from older cache files.
 */
const val PLAYBACK_CACHE_DIR_NAME = "playback-v1"
const val COVER_CACHE_DIR_NAME = "cover-v1"
const val DOWNLOAD_CACHE_DIR_NAME = "downloads-v1"
