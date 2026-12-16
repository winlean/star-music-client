package com.zxhhyj.music.domain.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 播放时长管理器（跨平台：不再使用 GlobalScope / Dispatchers.IO）
 */
object PlayerTimerManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    sealed class TimerType {
        data object Off : TimerType()
        data object Minutes15 : TimerType()
        data object Minutes30 : TimerType()
        data object Minutes45 : TimerType()
        data object Minutes60 : TimerType()
        data object CustomMinutes : TimerType()
    }

    var currentTimerType by mutableStateOf<TimerType>(TimerType.Off)
        private set

    var currentRemainingTime by mutableIntStateOf(0)
        private set

    private var timerJob: Job? = null

    fun startMinutes15Timer() {
        currentTimerType = TimerType.Minutes15
        customTimer(15 * 60 * 1000)
    }

    fun startMinutes30Timer() {
        currentTimerType = TimerType.Minutes30
        customTimer(30 * 60 * 1000)
    }

    fun startMinutes45Timer() {
        currentTimerType = TimerType.Minutes45
        customTimer(45 * 60 * 1000)
    }

    fun startMinutes60Timer() {
        currentTimerType = TimerType.Minutes60
        customTimer(60 * 60 * 1000)
    }

    /**
     * 启动自定义分钟计时器
     * @param durationInSeconds 计时器时长
     */
    fun startCustomTimer(durationInSeconds: Int) {
        currentTimerType = TimerType.CustomMinutes
        customTimer(durationInSeconds)
    }

    private fun customTimer(durationInSeconds: Int) {
        timerJob?.cancel()
        timerJob = scope.launch {
            var remaining = durationInSeconds
            currentRemainingTime = remaining
            while (remaining > 0) {
                delay(1000)
                remaining -= 1000
                currentRemainingTime = remaining
            }
            PlayerManager.clearPlayList()
            cancelTimer()
        }
    }

    fun cancelTimer() {
        currentTimerType = TimerType.Off
        currentRemainingTime = 0
        timerJob?.cancel()
        timerJob = null
    }
}
