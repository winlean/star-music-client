package com.zxhhyj.music.data.auth

/**
 * 带鉴权的 HTTP 响应（状态码 + 原文）。
 *
 * 从旧认证实现里搬出来的中立类型：账号门面、云曲库 Provider 与 Web 上传都依赖它，
 * 不应该再和某一种认证实现绑定。
 */
data class MusicHttpResponse(
    val status: Int,
    val body: String,
)
