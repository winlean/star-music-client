@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.zxhhyj.music

import com.zxhhyj.music.platform.attachIapBridge
import com.zxhhyj.music.platform.deliverIapResult
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.experimental.ExperimentalNativeApi

/**
 * 华为 IAP 通道的 C 导出，须位于 app-ohos 根模块才会进入 libkn_api.h 与 libkn.so 动态符号。
 */
@CName("StarIapBridgeReady")
fun starIapBridgeReady(invoker: COpaquePointer?) {
    attachIapBridge(invoker)
}

@CName("StarIapResult")
fun starIapResult(requestId: Int, payload: String) {
    deliverIapResult(requestId, payload)
}
