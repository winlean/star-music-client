package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable

/** HarmonyOS 没有平台级挂载 effect。 / HarmonyOS has no platform-level mounted effects. */
@Composable
internal actual fun PlatformMountedEffects() = Unit

/** HarmonyOS 没有额外播放设置行。 / HarmonyOS has no extra playback setting rows. */
internal actual fun platformExtraPlaybackRows(): List<SettingsRow> = emptyList()

/** HarmonyOS 没有额外个性化分组。 / HarmonyOS has no extra personalization sections. */
internal actual fun platformExtraPersonalizeSections(): List<PersonalizeSection> = emptyList()

@Composable
internal actual fun PlatformCloudUploadAction(onUploaded: suspend () -> Unit) = Unit
