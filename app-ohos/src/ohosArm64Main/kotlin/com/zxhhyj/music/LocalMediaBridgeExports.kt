@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.zxhhyj.music

import com.zxhhyj.music.platform.attachLocalMediaPicker
import com.zxhhyj.music.platform.deliverLocalMediaPickResult
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.experimental.ExperimentalNativeApi

/**
 * 本地媒体选择通道的 C 导出。
 *
 * 必须放在 app-ohos 根模块的源码集里：libkn_api.h 与动态符号只导出根模块自己的 @CName，
 * 依赖模块（:app klib）里的同名导出不会出现在 libkn.so 里，libentry.so 就链接不到。
 * C exports of the local-media picker channel. They must live in the app-ohos root module: only the
 * root module's @CName declarations end up in libkn_api.h and in libkn.so's dynamic symbols.
 */

/** ArkTS 侧注册入口；把 C++ 提供的 `int32_t(int32_t requestId, const int8_t* request, int32_t size)` 指针交给 Kotlin。 */
@CName("StarMediaBridgeReady")
fun starMediaBridgeReady(invoker: COpaquePointer?) {
    attachLocalMediaPicker(invoker)
}

/** ArkTS 侧汇报一次选择的结果。 */
@CName("StarMediaPickResult")
fun starMediaPickResult(requestId: Int, payload: String) {
    deliverLocalMediaPickResult(requestId, payload)
}
