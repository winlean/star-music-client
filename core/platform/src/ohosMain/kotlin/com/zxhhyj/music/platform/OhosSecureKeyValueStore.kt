package com.zxhhyj.music.platform

import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

actual fun createCredentialCipher(name: String): CredentialCipher? = OhosCredentialCipher(name)

/**
 * HarmonyOS HUKS 中的主密钥只负责认证凭据的加解密；密文统一写入 Storm。
 * ArkTS 侧读取/生成主密钥并执行 AES-GCM。桥接与加解密接口都是挂起调用，不阻塞主线程。
 */
internal class OhosCredentialCipher(private val storeName: String) : CredentialCipher {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class Request(
        val op: String,
        val store: String,
        val value: String? = null,
    )

    @Serializable
    private data class Reply(
        val status: String = "failed",
        val value: String? = null,
        val message: String? = null,
    )

    private suspend fun call(request: Request): Reply {
        val raw = OhosMediaBridge.call(json.encodeToString(Request.serializer(), request))
            ?: throw IOException("HarmonyOS credential cipher bridge is unavailable")
        val reply = runCatching { json.decodeFromString(Reply.serializer(), raw) }.getOrNull()
            ?: throw IOException("HarmonyOS credential cipher bridge returned a malformed payload")
        if (reply.status != "ok") {
            throw IOException(reply.message ?: "HarmonyOS credential cipher request failed")
        }
        return reply
    }

    override suspend fun encrypt(plaintext: String): String {
        val encoded = call(Request(op = "credential-encrypt", store = storeName, value = plaintext)).value
            ?: throw IOException("HarmonyOS credential cipher returned no value")
        if (!encoded.startsWith(CREDENTIAL_CIPHERTEXT_PREFIX)) {
            throw IOException("HarmonyOS credential cipher returned an unversioned payload")
        }
        return encoded
    }

    override suspend fun decrypt(ciphertext: String): String? {
        if (!ciphertext.startsWith(CREDENTIAL_CIPHERTEXT_PREFIX)) return null
        return try {
            call(Request(op = "credential-decrypt", store = storeName, value = ciphertext)).value
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
