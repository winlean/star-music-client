package com.zxhhyj.music.domain.model.auth

/**
 * 认证失败的类型化结果。
 *
 * 数据层只上报「失败类型 + HTTP 状态 + 服务端原始信息」，不生成任何界面文案；
 * 具体显示哪个字符串由 UI 层根据 [AuthErrorCode] 决定（§8.3 UI 反馈链路）。
 * Typed authentication failure. The data layer reports the failure kind, HTTP status and the raw server
 * message, but never produces UI copy; the UI maps [AuthErrorCode] to localized strings.
 */
data class AuthError(
    val code: AuthErrorCode,
    val httpStatus: Int? = null,
    val serverMessage: String? = null,
)

/** 认证失败类型；新增类型时 UI 侧必须补映射。 / Authentication failure kinds; the UI maps each one. */
enum class AuthErrorCode {
    LOGIN_FAILED,
    REGISTER_FAILED,
    MISSING_TOKEN,
    VERIFICATION_FAILED,
    LOGOUT_FAILED,
    CREDENTIAL_UNAVAILABLE,
    STORAGE_FAILED,
    HTTP,
}
