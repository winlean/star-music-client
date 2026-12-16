package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.rememberNotificationPermissionState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_pause
import com.zxhhyj.music.resources.is_playing_with_other_apps
import com.zxhhyj.music.ui.screen.personalize.PersonalizeDeviceRoundedCorners
import com.zxhhyj.sae.platform.audio.AudioBecomingNoisyManager

/** Android 平台挂载的 effect：音频变噪时暂停 + 通知权限请求。/ Android mounted effects: audio-becoming-noisy pause and notification permission. */
@Composable
internal actual fun PlatformMountedEffects() {
    val context = LocalContext.current
    val manager = remember(context) { AudioBecomingNoisyManager(context) { PlayerManager.pause() } }
    DisposableEffect(manager) {
        manager.setEnabled(true)
        onDispose { manager.setEnabled(false) }
    }
    if (SettingsController.AgreePrivacyPolicy) {
        val permission = rememberNotificationPermissionState()
        LaunchedEffect(permission.granted) {
            if (!permission.granted) permission.request()
        }
    }
}

/** Android 播放服务提供的音频焦点设置行。/ Audio-focus row provided by the Android playback service. */
internal actual fun platformExtraPlaybackRows(): List<SettingsRow> = listOf(
    switchRow(
        id = "playback.audio-focus",
        order = 10,
        icon = Res.drawable.ic_material_pause,
        title = Res.string.is_playing_with_other_apps,
        checked = { SettingsController.EnableIsPlayingWithOtherApps },
        onCheckedChange = { SettingsController.EnableIsPlayingWithOtherApps = it },
    ),
)

/** Android 31+ 的设备圆角个性化入口。/ Device rounded-corner personalization on Android 31+. */
internal actual fun platformExtraPersonalizeSections(): List<PersonalizeSection> = listOf(
    PersonalizeSection("device-rounded-corners", 20, "appearance", visible = { PlatformInfo.sdkInt >= 31 }) { _ ->
        PersonalizeDeviceRoundedCorners()
    },
)

@Composable
internal actual fun PlatformCloudUploadAction(onUploaded: suspend () -> Unit) = Unit
