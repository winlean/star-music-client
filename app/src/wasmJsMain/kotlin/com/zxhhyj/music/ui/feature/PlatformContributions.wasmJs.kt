package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable

/** 浏览器端没有额外的挂载副作用。 */
@Composable
internal actual fun PlatformMountedEffects() = Unit

/** 浏览器端没有平台专有的播放设置行。 */
internal actual fun platformExtraPlaybackRows(): List<SettingsRow> = emptyList()

/** 浏览器端没有平台专有的个性化分区。 */
internal actual fun platformExtraPersonalizeSections(): List<PersonalizeSection> = emptyList()
