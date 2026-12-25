package com.zxhhyj.sae.platform

import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability.*

/**
 * 各端实际本地来源清单。此处只有能力常量，不创建 HTTP client、文件库或播放器。
 * Actual source profiles, shared by platform adapters, lazy factories and local contract tests.
 */
object LocalStoreProfiles {
    val android: Set<LocalStoreCapability> =
        setOf(SYSTEM_LIBRARY, SCAN, IMPORT_FILES, IMPORT_DIRECTORY, READ_TEXT, DELETE, PLAYBACK_URI)

    /** 鸿蒙：本地库只引用用户授权的原文件，不复制，因此没有删除与外部歌词（文件不归应用所有）。 */
    val harmony: Set<LocalStoreCapability> = setOf(NATIVE_FILE_LIBRARY, SCAN, IMPORT_FILES, IMPORT_DIRECTORY, PLAYBACK_URI)
}
