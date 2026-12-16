package com.zxhhyj.music.platform

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual fun createCredentialCipher(name: String): CredentialCipher? =
    AndroidCredentialCipher(name)

/**
 * Android Keystore 中的 AES-256-GCM 密钥，只负责认证凭据的加解密；密文统一存入 Storm。
 * Keystore 只保存不可导出的密钥，不承载任何业务数据或密文持久化。
 */
internal class AndroidCredentialCipher(name: String) : CredentialCipher {
    private val alias: String = "star_music_secure_$name"
    private val key: SecretKey by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { loadOrCreateKey() }

    private fun loadOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    override suspend fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plaintext.encodeToByteArray())
        return CREDENTIAL_CIPHERTEXT_PREFIX +
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    override suspend fun decrypt(ciphertext: String): String? = runCatching {
        require(ciphertext.startsWith(CREDENTIAL_CIPHERTEXT_PREFIX)) { "unsupported secure value format" }
        val body = ciphertext.removePrefix(CREDENTIAL_CIPHERTEXT_PREFIX)
        val separator = body.indexOf(':')
        require(separator > 0) { "malformed secure value" }
        val iv = Base64.decode(body.substring(0, separator), Base64.NO_WRAP)
        val encrypted = Base64.decode(body.substring(separator + 1), Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.doFinal(encrypted).decodeToString()
    }.getOrNull()

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
