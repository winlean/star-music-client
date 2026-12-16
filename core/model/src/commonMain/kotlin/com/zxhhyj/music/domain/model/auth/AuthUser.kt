package com.zxhhyj.music.domain.model.auth

import kotlinx.serialization.Serializable

/**
 * 登录用户信息。Star Music 账号是唯一身份；命名与旧 Kaus 体系解耦。
 * Signed-in user. Star Music is the only identity; the name no longer references the retired Kaus system.
 */
@Serializable
data class AccountUser(
    val sub: String,
    val email: String? = null,
    val emailVerified: Boolean = false,
    val clientId: String? = null,
    val scope: String? = null,
)

/** 登录流程阶段（从 data/auth 下沉到 model）。 / Login flow stage, moved from data/auth into the model. */
enum class LoginStage {
    CREDENTIALS,
    CODE,
    LOGGED_IN,
}
