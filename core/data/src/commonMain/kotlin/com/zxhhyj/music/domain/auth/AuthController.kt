package com.zxhhyj.music.domain.auth

import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.domain.model.auth.AuthError
import com.zxhhyj.music.domain.model.auth.LoginStage

/**
 * 登录 / 注册的唯一入口。
 *
 * 三端统一使用 Star Music 账号（邮箱 + 验证码 + 密码），不再按平台分流到旧 Kaus 实现。
 * UI 只依赖本控制器，不直接依赖 data 层实现。
 *
 * Single entry point for authentication. All three platforms use Star Music accounts
 * (email + verification code + password); the retired Kaus implementation is gone, so there is
 * no platform-specific second path anymore.
 */
object AuthController {

    val user get() = StarMusicAuthRepository.user
    val busy get() = StarMusicAuthRepository.busy
    val error: AuthError? get() = StarMusicAuthRepository.error
    val stage get() = StarMusicAuthRepository.stage
    val isLoggedIn get() = user != null

    fun clearError() = StarMusicAuthRepository.clearError()
    fun resetFlow() = StarMusicAuthRepository.resetFlow()

    suspend fun preloadStore() = StarMusicAuthRepository.preloadStore()

    suspend fun login(email: String, password: String): Boolean =
        StarMusicAuthRepository.login(email, password)

    /** 注册第一步：请求邮箱验证码。 / Registration step 1: request the email code. */
    suspend fun register(email: String, password: String): Boolean =
        StarMusicAuthRepository.register(email, password)

    /** 注册第二步：验证码 + 密码换会话。 / Registration step 2: exchange code + password for a session. */
    suspend fun verify(code: String, password: String): Boolean =
        StarMusicAuthRepository.verify(code, password)

    suspend fun restoreSession(): Boolean = StarMusicAuthRepository.restoreSession()

    suspend fun logout() = StarMusicAuthRepository.logout()
}
