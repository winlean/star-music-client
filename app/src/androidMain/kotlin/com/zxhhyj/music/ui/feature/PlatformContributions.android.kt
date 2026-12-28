package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.AndroidDocumentPicker
import com.zxhhyj.music.platform.AndroidUploadFileHandle
import com.zxhhyj.music.platform.AndroidUploadPickResult
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.rememberNotificationPermissionState
import com.zxhhyj.music.ui.screen.personalize.PersonalizeDeviceRoundedCorners

/** Android 平台挂载的 effect：通知权限请求（音频变噪监听已下沉至 StarMusicService）。/ Android mounted effects: notification permission (audio-becoming-noisy listener lives in StarMusicService). */
@Composable
internal actual fun PlatformMountedEffects() {
    if (SettingsController.AgreePrivacyPolicy) {
        val permission = rememberNotificationPermissionState()
        LaunchedEffect(permission.granted) {
            if (!permission.granted) permission.request()
        }
    }
}

/** Android 播放服务提供的音频焦点设置行。/ Audio-focus row provided by the Android playback service. */
internal actual fun platformExtraPlaybackRows(): List<SettingsRow> = listOf(
    AllowConcurrentPlaybackSettingRow,
)

/** Android 31+ 的设备圆角个性化入口。/ Device rounded-corner personalization on Android 31+. */
internal actual fun platformExtraPersonalizeSections(): List<PersonalizeSection> = listOf(
    PersonalizeSection("device-rounded-corners", 20, "appearance", visible = { PlatformInfo.sdkInt >= 31 }) { _ ->
        PersonalizeDeviceRoundedCorners()
    },
)

@Composable
internal actual fun PlatformCloudUploadAction(
    onQuotaExceeded: suspend () -> Unit,
    onUploaded: suspend () -> Unit,
) {
    NativeCloudUploadAction(
        pickFile = {
            when (val result = AndroidDocumentPicker.pickSingleAudioForUpload()) {
                AndroidUploadPickResult.Cancelled -> NativeUploadPickResult.Cancelled
                is AndroidUploadPickResult.Failure -> NativeUploadPickResult.Failure(result.message)
                is AndroidUploadPickResult.Selected -> NativeUploadPickResult.Selected(result.file.toUploadSource())
            }
        },
        onQuotaExceeded = onQuotaExceeded,
        onUploaded = onUploaded,
    )
}

private fun AndroidUploadFileHandle.toUploadSource(): NativeUploadSource = object : NativeUploadSource {
    override val fileName: String = this@toUploadSource.fileName
    override val sizeBytes: Long = this@toUploadSource.sizeBytes
    override suspend fun read(buffer: ByteArray): Int = this@toUploadSource.read(buffer)
    override fun close() = this@toUploadSource.close()
}
