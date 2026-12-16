package com.zxhhyj.music.platform

/** Web 没有系统密钥服务：认证数据仍写入 Storm（IndexedDB 上的 SQLite），不做额外加密。 */
actual fun createCredentialCipher(name: String): CredentialCipher? = null
