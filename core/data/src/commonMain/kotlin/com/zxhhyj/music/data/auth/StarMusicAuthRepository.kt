package com.zxhhyj.music.data.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zxhhyj.music.data.cache.AppCache
import com.zxhhyj.music.data.cache.CachePolicy
import com.zxhhyj.music.data.cache.CachedResource
import com.zxhhyj.music.data.local.kv.createKeyValueStore
import com.zxhhyj.music.data.settings.SettingRepository
import com.zxhhyj.music.domain.model.auth.AuthError
import com.zxhhyj.music.domain.model.auth.AuthErrorCode
import com.zxhhyj.music.domain.model.auth.AccountUser
import com.zxhhyj.music.domain.model.auth.LoginStage
import com.zxhhyj.music.platform.KeyValueStore
import com.zxhhyj.music.platform.CredentialCipher
import com.zxhhyj.music.platform.CREDENTIAL_CIPHERTEXT_PREFIX
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.createCredentialCipher
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.music.protocol.StarMusicApiPaths
import com.zxhhyj.sae.util.StableHash
import com.zxhhyj.starmusic.cloud.CloudAuthError
import com.zxhhyj.starmusic.cloud.CloudAuthErrorCode
import com.zxhhyj.starmusic.cloud.CloudSession
import com.zxhhyj.starmusic.cloud.CloudHttpResponse
import com.zxhhyj.starmusic.cloud.CloudStorage
import com.zxhhyj.starmusic.cloud.CloudTransport
import com.zxhhyj.starmusic.cloud.CredentialAvailability
import com.zxhhyj.starmusic.cloud.StarMusicCloudSdk
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/**
 * 应用侧的云账号门面：把 SDK 的会话状态映射成 Compose 状态与 app 的认证模型。
 *
 * 认证、令牌刷新、账号切换与媒体接口都在 `:sdk:star-music-sdk` 里；这里只做三件事：
 * 注入平台实现（HTTP 传输、键值存储、服务器地址），把 SDK 的结果同步到 Compose 状态，
 * 以及保持 `AuthController` / UI 既有的成员与方法签名不变。
 *
 * App-side facade over the cloud SDK: injects platform implementations, mirrors the SDK session
 * into Compose state and app auth models, and keeps the existing `AuthController`/UI surface stable.
 */
object StarMusicAuthRepository {

    internal val sdk: StarMusicCloudSdk = StarMusicCloudSdk(
        transport = PlatformCloudTransport,
        storage = AuthCloudStorage,
        serverUrl = { SettingRepository.MusicServerUrl },
        onEmailRemembered = { SettingRepository.LastLoginEmail = it },
        // 令牌刷新失败、被 401 清除或退出登录时，应用层状态要与 SDK 同步。
        onSessionChanged = { mirrorSession() },
    )

    var user by mutableStateOf<AccountUser?>(null)
        private set
    /** 已持久化但可能尚未通过在线校验的会话；离线时用于确认本地下载归属。 */
    var storedSession by mutableStateOf<CloudSession?>(null)
        private set
    var sessionServerUrl by mutableStateOf<String?>(null)
        private set
    var sessionGeneration by mutableStateOf(0L)
        private set
    var stage by mutableStateOf(LoginStage.CREDENTIALS)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<AuthError?>(null)
        private set

    val isLoggedIn: Boolean get() = user != null

    fun clearError() {
        sdk.clearError()
        error = null
    }

    fun resetFlow() {
        if (busy) return
        sdk.resetAuthFlow()
        mirrorSession()
    }

    suspend fun preloadStore() {
        sdk.preload()
        mirrorSession()
    }

    suspend fun login(email: String, password: String): Boolean = authOperation {
        sdk.login(email, password)
    }

    /** 注册第一步：请求验证码。 / Registration step 1: request the code. */
    suspend fun register(email: String, password: String): Boolean {
        require(password.length >= 12)
        return authOperation { sdk.requestRegistrationCode(email) }
    }

    /** 注册第二步：验证码 + 密码换会话。 / Registration step 2: exchange the code for a session. */
    suspend fun verify(code: String, password: String): Boolean = authOperation {
        sdk.completeRegistration(code, password)
    }

    suspend fun restoreSession(): Boolean = authOperation {
        // 验证请求可命中短期缓存，避免每次冷启动都为同一 token 再请求一次配额接口。
        // 缓存只作用于 restoreSession 的验证请求；额度页面等其他请求仍走实时网络。
        PlatformCloudTransport.withValidationCache { sdk.restoreSession() }
    }

    suspend fun logout() {
        busy = true
        try {
            sdk.logout()
        } finally {
            mirrorSession()
            busy = false
        }
    }

    /** 带鉴权的媒体请求；未登录返回 401。401 之后会话可能已被清掉，这里顺手同步一次。 */
    suspend fun musicRequest(method: String, path: String, body: String? = null): MusicHttpResponse {
        val response = sdk.request(method, path, body)
        if (response.status == 401) mirrorSession()
        return MusicHttpResponse(response.status, response.body)
    }

    /**
     * 两步上传的鉴权部分：账号或代数对不上直接 401，其余交给 SDK 取票据并校验。
     * Auth side of the two-step upload; an account or generation mismatch short-circuits to 401.
     */
    suspend fun musicUploadRequest(
        expectedServer: String,
        expectedGeneration: Long,
        sizeBytes: Long,
        send: suspend (url: String, authorization: String) -> MusicHttpResponse,
    ): MusicHttpResponse {
        val response = sdk.uploadRequest(expectedServer, expectedGeneration, sizeBytes) { url, authorization ->
            send(url, authorization).toCloudResponse()
        }
        if (response.status in 200..299) PlatformCloudTransport.invalidateReads()
        if (response.status == 401) mirrorSession()
        return MusicHttpResponse(response.status, response.body)
    }

    private suspend fun authOperation(action: suspend () -> Boolean): Boolean {
        busy = true
        try {
            return action()
        } finally {
            mirrorSession()
            busy = false
        }
    }

    private fun mirrorSession() {
        val sdkUser = sdk.user
        user = sdkUser?.let { AccountUser(sub = it.id, email = it.email, emailVerified = true) }
        storedSession = sdk.storedSession
        sessionServerUrl = sdk.session?.serverUrl
        sessionGeneration = sdk.generation
        stage = when {
            sdk.isLoggedIn -> LoginStage.LOGGED_IN
            sdk.awaitingCode -> LoginStage.CODE
            else -> LoginStage.CREDENTIALS
        }
        error = sdk.lastError?.toAuthError()
    }
}

/** 平台 HTTP 传输 → SDK 传输。 / Platform transport to the SDK transport. */
private object PlatformCloudTransport : CloudTransport {
    private val policy = CloudRequestPolicy()
    suspend fun invalidateReads() = policy.invalidateReads()

    private const val VALIDATION_CACHE_FRESH_MS: Long = 24L * 60 * 60 * 1000

    @Volatile
    private var useValidationCache: Boolean = false

    suspend fun <T> withValidationCache(block: suspend () -> T): T {
        useValidationCache = true
        try {
            return block()
        } finally {
            useValidationCache = false
        }
    }

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): CloudHttpResponse {
        val authorization = headers["Authorization"]
        val cacheableValidation = useValidationCache && method == "GET" && body == null &&
            authorization != null && url.endsWith(StarMusicApiPaths.QUOTA)
        if (!cacheableValidation) return networkRequest(method, url, headers, body)

        val resource = validationResource(url, authorization)
        val snapshot = resource.refresh(shouldCache = { it.status == 200 }) {
            val response = networkRequest(method, url, headers, body)
            CachedQuotaResponse(response.status, response.body)
        }
        if (snapshot.value.status == 401 || snapshot.value.status == 403) resource.invalidate()
        return snapshot.value.toCloudResponse()
    }

    private fun validationResource(url: String, authorization: String): CachedResource<CachedQuotaResponse> =
        AppCache.registry.resource(
            key = "auth.validation.${StableHash.sha256Hex("$url\n$authorization")}",
            serializer = CachedQuotaResponse.serializer(),
            policy = CachePolicy(
                schemaVersion = 1,
                freshForMs = VALIDATION_CACHE_FRESH_MS,
                allowStaleOnError = true,
            ),
        )

    private suspend fun networkRequest(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): CloudHttpResponse {
        val response = policy.send(method, url, headers["Authorization"]) {
            mediaHttpTransport.request(method, url, headers, body)
        }
        // Also protect clients built against the earlier SDK snapshot, which treated 503 as legacy.
        if (response.status == 503 && url.endsWith(StarMusicApiPaths.MEDIA_UPLOAD_GRANTS)) {
            throw com.zxhhyj.starmusic.cloud.CloudHttpException(response.status, response.body)
        }
        return response.toCloudResponse()
    }
}

@Serializable
private data class CachedQuotaResponse(val status: Int, val body: String)

private fun CachedQuotaResponse.toCloudResponse(): CloudHttpResponse = CloudHttpResponse(status, body)

/**
 * 认证专用存储：统一写入 Storm，原生平台的加密能力只负责加解密。
 *
 * 不读取、不迁移、不回退任何历史版本数据。原生平台以显式版本前缀的密文写入 Storm；
 * 加密、写库或校验落盘失败都会向上抛出，由 SDK 回滚并上报，绝不静默改用明文或旧存储。
 */
private object AuthCloudStorage : CloudStorage {
    private val store by lazy { createKeyValueStore("star_music_auth_v1") }
    private val cipher by lazy { createCredentialCipher("star_music_auth_v1") }
    private val delegate: CloudStorage by lazy { StormAuthStorage(store, cipher) }

    override fun getString(key: String): String? = delegate.getString(key)
    override fun entryState(key: String): CredentialAvailability = delegate.entryState(key)
    override suspend fun putString(key: String, value: String) = delegate.putString(key, value)
    override suspend fun remove(key: String) = delegate.remove(key)
    override suspend fun preload() = delegate.preload()
    override suspend fun flush() = delegate.flush()
    override suspend fun flushVerified() = delegate.flushVerified()
}

/**
 * Storm 上的认证存储：明文只保存在内存，落盘值是当前版本的密文（浏览器无系统密钥服务时
 * 为 Storm 明文）。读取时只接受当前密文格式，不把损坏值或被移除的密钥当成可用身份。
 */
internal class StormAuthStorage(
    private val store: KeyValueStore,
    private val cipher: CredentialCipher?,
    private val keys: List<String> = listOf("session", "device_id"),
) : CloudStorage {
    private val plaintext = mutableMapOf<String, String>()
    private val states = mutableMapOf<String, CredentialAvailability>()

    override fun getString(key: String): String? = plaintext[key]

    override fun entryState(key: String): CredentialAvailability =
        states[key] ?: CredentialAvailability.Missing

    override suspend fun putString(key: String, value: String) {
        check(entryState(key) != CredentialAvailability.Unavailable) {
            "Credential $key is temporarily unavailable"
        }
        store.putString(key, encode(value))
        plaintext[key] = value
        states[key] = CredentialAvailability.Available
    }

    override suspend fun remove(key: String) {
        check(entryState(key) != CredentialAvailability.Unavailable) {
            "Credential $key is temporarily unavailable"
        }
        store.remove(key)
        plaintext.remove(key)
        states[key] = CredentialAvailability.Missing
    }

    override suspend fun preload() {
        store.preload()
        refreshStates()
    }

    override suspend fun flush() = store.flush()

    override suspend fun flushVerified() {
        try {
            store.flushVerified()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            // Storm 校验失败时会恢复为已落盘值；同步内存快照，SDK 随后可回滚到旧值。
            reload()
            throw error
        }
    }

    private suspend fun reload() {
        refreshStates()
    }

    private suspend fun refreshStates() {
        plaintext.clear()
        states.clear()
        for (key in keys) {
            val raw = store.getString(key)
            if (raw == null) {
                states[key] = CredentialAvailability.Missing
                continue
            }
            when (val decoded = decodeStored(key, raw)) {
                is DecodedCredential.Value -> {
                    plaintext[key] = decoded.value
                    states[key] = CredentialAvailability.Available
                }
                DecodedCredential.Unsupported -> states[key] = CredentialAvailability.Missing
                DecodedCredential.Unavailable -> states[key] = CredentialAvailability.Unavailable
            }
        }
    }

    private suspend fun encode(value: String): String {
        val c = cipher ?: return value
        val encoded = c.encrypt(value)
        check(encoded.startsWith(CREDENTIAL_CIPHERTEXT_PREFIX)) {
            "Credential cipher returned a payload without the current version prefix"
        }
        return encoded
    }

    private suspend fun decodeStored(key: String, raw: String): DecodedCredential {
        val c = cipher ?: return DecodedCredential.Value(raw)
        if (!raw.startsWith(CREDENTIAL_CIPHERTEXT_PREFIX)) {
            PlatformLog.e("AuthStorage", "Ignoring credential $key with unsupported format", null)
            return DecodedCredential.Unsupported
        }
        return try {
            val value = c.decrypt(raw)
            if (value == null) {
                PlatformLog.e("AuthStorage", "Unable to decrypt credential $key", null)
                DecodedCredential.Unavailable
            } else {
                DecodedCredential.Value(value)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PlatformLog.e("AuthStorage", "Unable to decrypt credential $key", error)
            DecodedCredential.Unavailable
        }
    }

    private sealed interface DecodedCredential {
        data class Value(val value: String) : DecodedCredential
        data object Unsupported : DecodedCredential
        data object Unavailable : DecodedCredential
    }
}

private fun com.zxhhyj.sae.data.media.http.MediaHttpResponse.toCloudResponse(): CloudHttpResponse =
    CloudHttpResponse(status = status, body = body)

private fun MusicHttpResponse.toCloudResponse(): CloudHttpResponse =
    CloudHttpResponse(status = status, body = body)

private fun CloudAuthError.toAuthError(): AuthError = AuthError(
    code = when (code) {
        CloudAuthErrorCode.LOGIN_FAILED -> AuthErrorCode.LOGIN_FAILED
        CloudAuthErrorCode.REGISTER_FAILED -> AuthErrorCode.REGISTER_FAILED
        CloudAuthErrorCode.VERIFICATION_FAILED -> AuthErrorCode.VERIFICATION_FAILED
        CloudAuthErrorCode.LOGOUT_FAILED -> AuthErrorCode.LOGOUT_FAILED
        CloudAuthErrorCode.MISSING_TOKEN -> AuthErrorCode.MISSING_TOKEN
        CloudAuthErrorCode.CREDENTIAL_UNAVAILABLE -> AuthErrorCode.CREDENTIAL_UNAVAILABLE
        CloudAuthErrorCode.STORAGE_FAILED -> AuthErrorCode.STORAGE_FAILED
        CloudAuthErrorCode.HTTP -> AuthErrorCode.HTTP
    },
    httpStatus = httpStatus,
    serverMessage = serverMessage,
)
