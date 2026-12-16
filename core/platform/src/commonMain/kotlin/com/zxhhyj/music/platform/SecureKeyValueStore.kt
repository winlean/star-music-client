package com.zxhhyj.music.platform

/**
 * 原生平台的凭据加解密能力：Android 使用 Keystore，HarmonyOS 使用系统密钥服务（HUKS）。
 *
 * 存储统一由 Storm 提供，平台实现只负责把明文加密成可持久化的字符串，或在读取时解密。
 * 浏览器没有等价的系统密钥服务，返回 null 表示无需加密。
 */
interface CredentialCipher {
    suspend fun encrypt(plaintext: String): String

    /** 解密失败（损坏、密钥失效或并非当前密文格式）时返回 null。 */
    suspend fun decrypt(ciphertext: String): String?
}

expect fun createCredentialCipher(name: String): CredentialCipher?

/** 当前密文的显式版本前缀；读取时严格校验，不接受旧格式密文或未加密明文。 */
const val CREDENTIAL_CIPHERTEXT_PREFIX: String = "v1:"
