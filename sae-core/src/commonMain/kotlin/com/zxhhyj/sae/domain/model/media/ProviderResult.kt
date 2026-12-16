package com.zxhhyj.sae.domain.model.media

/** 结构化 provider 错误码。 / Structured provider error codes. */
enum class ProviderErrorCode {
    UNAUTHORIZED,
    NOT_FOUND,
    NETWORK,
    RATE_LIMITED,
    UNSUPPORTED,
    INVALID_CONFIG,
    IO,
    UNKNOWN,

    /** 本地文件不存在或无法访问。 / The local file is missing or inaccessible. */
    LOCAL_FILE_UNAVAILABLE,
}

/** provider 错误。 / Provider error value. */
data class ProviderError(
    val code: ProviderErrorCode,
    val message: String,
    val retryAfterMs: Long? = null,
    val cause: Throwable? = null,
)

/**
 * provider 操作结果。
 *
 * 结果协议被 UI、domain 与 data 共用，因此连同错误值一起放在 model 内核，
 * data 层的 provider SPI 只负责契约与实现。
 * Result of a provider operation. The result protocol (including its error value) is shared by UI,
 * domain and data, so it lives in the model core; the data-layer provider SPI only holds the
 * contract and implementations.
 */
sealed interface ProviderResult<out T> {
    data class Success<T>(val value: T) : ProviderResult<T>
    data class Failure(val error: ProviderError) : ProviderResult<Nothing>
}
