package com.zxhhyj.music.data.local.kv

import com.zxhhyj.music.platform.KeyValueStore

/** 创建（或复用）一个命名的键值存储；实现从 platform 移到 data 层。 / Creates or reuses the named key-value store. */
fun createKeyValueStore(name: String): KeyValueStore = KeyValueStores.get(name)
