@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.zxhhyj.music

import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.platform.OhosSystemBridge
import com.zxhhyj.music.platform.attachSystemBridge
import com.zxhhyj.music.platform.deliverMediaSessionCommand
import com.zxhhyj.music.platform.deliverOpenExternalUri
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.experimental.ExperimentalNativeApi

/**
 * 系统能力与 AVSession 播控通道的 C 导出，须位于 app-ohos 根模块才会进入 libkn_api.h 与 libkn.so 动态符号。
 * C exports of the system and AVSession channel; must live in the app-ohos root module.
 */
@CName("StarSystemBridgeReady")
fun starSystemBridgeReady(invoker: COpaquePointer?, playback: COpaquePointer?) {
    attachSystemBridge(invoker, playback)
}

@CName("StarSpatialAudioStatus")
fun starSpatialAudioStatus(supported: Int, enabled: Int) {
    fun flag(value: Int) = when (value) {
        0 -> false
        1 -> true
        else -> null
    }
    OhosSystemBridge.updateSpatialization(flag(supported), flag(enabled))
}

@CName("StarMediaSessionCommand")
fun starMediaSessionCommand(action: String, positionMs: Long) {
    deliverMediaSessionCommand(action, positionMs)
}

@CName("StarFlushPendingWrites")
fun starFlushPendingWrites() {
    AppInitializer.flushPendingWritesAsync()
}

@CName("StarOpenExternalUri")
fun starOpenExternalUri(uri: String) {
    deliverOpenExternalUri(uri)
}
