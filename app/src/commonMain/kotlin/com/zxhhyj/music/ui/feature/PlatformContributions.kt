package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 平台在共享外壳挂载时组合的副作用。 / Platform effects composed when the shared shell mounts. */
@Composable
internal expect fun PlatformMountedEffects()

/** 平台独立的播放设置行。 / Platform-specific extra playback settings rows. */
internal expect fun platformExtraPlaybackRows(): List<SettingsRow>

/** 平台独立的个性化分区。 / Platform-specific extra personalization sections. */
internal expect fun platformExtraPersonalizeSections(): List<PersonalizeSection>

internal var cloudUploadInProgress by mutableStateOf(false)

@Composable
internal expect fun PlatformCloudUploadAction(
    onQuotaExceeded: suspend () -> Unit,
    onUploaded: suspend () -> Unit,
)
