package com.zxhhyj.music.ui.sheet

import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.playback.PlayerTimerManager
import com.zxhhyj.music.domain.playback.PlayerTimerManager.TimerType
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.custom
import com.zxhhyj.music.resources.minutes_15
import com.zxhhyj.music.resources.minutes_30
import com.zxhhyj.music.resources.minutes_45
import com.zxhhyj.music.resources.minutes_60
import com.zxhhyj.music.resources.offed
import com.zxhhyj.music.resources.timer
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.ui.basic.Text
import org.jetbrains.compose.resources.stringResource

private val TimerType.itemName
    @Composable get() = when (this) {
        TimerType.CustomMinutes -> stringResource(Res.string.custom)
        TimerType.Minutes15 -> stringResource(Res.string.minutes_15)
        TimerType.Minutes30 -> stringResource(Res.string.minutes_30)
        TimerType.Minutes45 -> stringResource(Res.string.minutes_45)
        TimerType.Minutes60 -> stringResource(Res.string.minutes_60)
        TimerType.Off -> stringResource(Res.string.offed)
    }


@Composable
fun TimerSheet() {
    val actions = LocalOverlayActions.current
    val current = PlayerTimerManager.currentTimerType
    MusicChoiceSheet(
        title = stringResource(Res.string.timer),
        options = listOf(
            TimerType.Off,
            TimerType.Minutes15,
            TimerType.Minutes30,
            TimerType.Minutes45,
            TimerType.Minutes60,
            TimerType.CustomMinutes,
        ),
        selected = current,
        label = { it.itemName },
        detail = {
            if (it == current && it != TimerType.Off) {
                Text(text = PlayerTimerManager.currentRemainingTime.toTimeString())
            }
        },
    ) { type ->
        if (current != type) {
            when (type) {
                TimerType.CustomMinutes -> actions.showCustomTimer()
                TimerType.Minutes15 -> PlayerTimerManager.startMinutes15Timer()
                TimerType.Minutes30 -> PlayerTimerManager.startMinutes30Timer()
                TimerType.Minutes45 -> PlayerTimerManager.startMinutes45Timer()
                TimerType.Minutes60 -> PlayerTimerManager.startMinutes60Timer()
                TimerType.Off -> PlayerTimerManager.cancelTimer()
            }
        }
    }
}
