package com.zxhhyj.music.platform

/**
 * HarmonyOS 显式下载：先把文件写进应用沙箱的 `downloads/`。
 *
 * 真正落到系统「文件」里需要额外的媒体库写入授权与 ArkTS 调用，当前环境没有 DevEco 可验证，
 * 因此这里返回 null，界面按「本平台暂不支持保存到用户目录」处理，而不是把缓存冒充下载。
 */
actual fun createDownloadTargetFactory(): DownloadTargetFactory? = null


actual fun removeDownloadedFile(location: String): Boolean = false


actual fun downloadedFileExists(location: String): Boolean = false
