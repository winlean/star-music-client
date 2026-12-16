package com.zxhhyj.music.domain.library

import com.zxhhyj.sae.data.media.provider.navidrome.NavidromeConfig
import com.zxhhyj.sae.data.media.provider.navidrome.toJson as navidromeConfigToJson
import kotlinx.serialization.json.JsonObject

/**
 * 媒体源配置 → JSON 的 domain 侧转换入口。
 *
 * 序列化细节仍由 data 层 provider 负责；UI 通过这里转换，不再 import provider 实现。
 * Domain-side conversion from source configs to JSON. The data layer still owns serialization details;
 * the UI converts through here instead of importing provider implementations.
 */
/** Navidrome 连接的配置转换；序列化细节由共享的 provider 配置类型负责。 / Navidrome config conversion. */
fun NavidromeConfig.toConfigJson(): JsonObject = this.navidromeConfigToJson()
