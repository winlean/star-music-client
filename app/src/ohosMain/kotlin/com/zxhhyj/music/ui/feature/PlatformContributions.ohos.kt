package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import com.zxhhyj.music.platform.OhosCloudUploadPicker
import com.zxhhyj.music.platform.OhosUploadFileHandle
import com.zxhhyj.music.platform.OhosUploadPickResult

/** HarmonyOS 没有平台级挂载 effect。 / HarmonyOS has no platform-level mounted effects. */
@Composable
internal actual fun PlatformMountedEffects() = Unit

/** HarmonyOS 提供的音频焦点/同播设置行。 / Audio-focus / co-playback row provided by HarmonyOS. */
internal actual fun platformExtraPlaybackRows(): List<SettingsRow> = listOf(
    AllowConcurrentPlaybackSettingRow,
)

/** HarmonyOS 没有额外个性化分组。 / HarmonyOS has no extra personalization sections. */
internal actual fun platformExtraPersonalizeSections(): List<PersonalizeSection> = emptyList()

@Composable
internal actual fun PlatformCloudUploadAction(
    onQuotaExceeded: suspend () -> Unit,
    onUploaded: suspend () -> Unit,
) {
    NativeCloudUploadAction(
        pickFile = {
            when (val result = OhosCloudUploadPicker.pickSingleAudio(CLOUD_UPLOAD_SUFFIXES)) {
                OhosUploadPickResult.Cancelled -> NativeUploadPickResult.Cancelled
                is OhosUploadPickResult.Failure -> NativeUploadPickResult.Failure(result.message)
                is OhosUploadPickResult.Selected -> NativeUploadPickResult.Selected(result.file.toUploadSource())
            }
        },
        onQuotaExceeded = onQuotaExceeded,
        onUploaded = onUploaded,
    )
}

private fun OhosUploadFileHandle.toUploadSource(): NativeUploadSource = object : NativeUploadSource {
    override val fileName: String = this@toUploadSource.fileName
    override val sizeBytes: Long = this@toUploadSource.sizeBytes
    override suspend fun read(buffer: ByteArray): Int = this@toUploadSource.read(buffer)
    override fun close() = this@toUploadSource.close()
}
