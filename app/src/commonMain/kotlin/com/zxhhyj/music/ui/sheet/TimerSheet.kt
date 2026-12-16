package com.zxhhyj.music.ui.sheet

import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.domain.playback.PlayerTimerManager
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.resources.custom
import com.zxhhyj.music.resources.minutes_15
import com.zxhhyj.music.resources.minutes_30
import com.zxhhyj.music.resources.minutes_45
import com.zxhhyj.music.resources.minutes_60
import com.zxhhyj.music.resources.offed
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

private val PlayerTimerManager.TimerType.itemName
    @Composable get() = when (this) {
        PlayerTimerManager.TimerType.CustomMinutes -> stringResource(Res.string.custom)
        PlayerTimerManager.TimerType.Minutes15 -> stringResource(Res.string.minutes_15)
        PlayerTimerManager.TimerType.Minutes30 -> stringResource(Res.string.minutes_30)
        PlayerTimerManager.TimerType.Minutes45 -> stringResource(Res.string.minutes_45)
        PlayerTimerManager.TimerType.Minutes60 -> stringResource(Res.string.minutes_60)
        PlayerTimerManager.TimerType.Off -> stringResource(Res.string.offed)
    }


@Composable
fun TimerSheet() {
    val actions = LocalOverlayActions.current
    ItemSpacer()
    RoundColumn {
        val timerTypeList = listOf(
            PlayerTimerManager.TimerType.Off,
            PlayerTimerManager.TimerType.Minutes15,
            PlayerTimerManager.TimerType.Minutes30,
            PlayerTimerManager.TimerType.Minutes45,
            PlayerTimerManager.TimerType.Minutes60,
            PlayerTimerManager.TimerType.CustomMinutes
        )
        timerTypeList.forEachIndexed { index, timerType ->
            ItemCheckbox(
                text = { Text(text = timerType.itemName) },
                subText = {
                    when (timerType) {
                        PlayerTimerManager.TimerType.Off -> {}

                        else -> {
                            if (PlayerTimerManager.currentTimerType == timerType) {
                                Text(text = PlayerTimerManager.currentRemainingTime.toTimeString())
                            }
                        }
                    }
                },
                checked = PlayerTimerManager.currentTimerType == timerType,
                onCheckedChange = {
                    if (it) {
                        when (timerType) {
                            PlayerTimerManager.TimerType.CustomMinutes -> {
                                actions.showCustomTimer()
                            }

                            PlayerTimerManager.TimerType.Minutes15 -> {
                                PlayerTimerManager.startMinutes15Timer()
                            }

                            PlayerTimerManager.TimerType.Minutes30 -> {
                                PlayerTimerManager.startMinutes30Timer()
                            }

                            PlayerTimerManager.TimerType.Minutes45 -> {
                                PlayerTimerManager.startMinutes45Timer()
                            }

                            PlayerTimerManager.TimerType.Minutes60 -> {
                                PlayerTimerManager.startMinutes60Timer()
                            }

                            PlayerTimerManager.TimerType.Off -> {
                                PlayerTimerManager.cancelTimer()
                            }
                        }
                    }
                }
            )
            if (index != timerTypeList.size - 1) {
                ItemDivider()
            }
        }
    }
}
