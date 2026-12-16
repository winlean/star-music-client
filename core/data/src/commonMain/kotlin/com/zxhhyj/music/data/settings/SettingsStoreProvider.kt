package com.zxhhyj.music.data.settings

import com.zxhhyj.music.platform.KeyValueStore
import com.zxhhyj.music.data.local.kv.createKeyValueStore

/**
 * 惰性创建全局键值存储；Android 端要求在 Application.onCreate 之后访问。 * Lazily creates the process-wide key-value store; Android requires access after Application.onCreate.
 */
object SettingsStoreHolder {
    val store: KeyValueStore by lazy { createKeyValueStore("star_music_settings") }
}

val settingsStore: KeyValueStore
    get() = SettingsStoreHolder.store
