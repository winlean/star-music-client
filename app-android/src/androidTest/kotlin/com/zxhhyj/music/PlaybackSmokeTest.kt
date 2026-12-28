package com.zxhhyj.music

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.mediaLibrary
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class PlaybackSmokeTest {
    @Test
    fun launchAndPlayLocalFlac() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        val track = File.createTempFile("smoke-", ".flac", context.cacheDir)
        try {
            instrumentation.context.assets.open("silence-44-s.flac").use { input ->
                track.outputStream().use { input.copyTo(it) }
            }
            runBlocking {
                withTimeout(30_000) { AppInitializer.awaitPlaybackReady() }
                val song = assertNotNull(mediaLibrary.readSong(track.absolutePath, id = null))
                assertEquals(44_100, song.samplingRate)
                assertEquals(2, song.channels)

                try {
                    PlayerManager.play(listOf(song), 0)
                    withTimeout(15_000) { PlayerManager.progress.first { it >= 200 } }
                    assertTrue(PlayerManager.duration.value in 3600..3800)
                    assertFalse(PlayerManager.pause.value)

                    PlayerManager.pause()
                    withTimeout(5_000) { PlayerManager.pause.first { it } }
                    PlayerManager.seekTo(2000)
                    withTimeout(5_000) { PlayerManager.progress.first { it in 1900..2100 } }
                    assertTrue(PlayerManager.pause.value)

                    PlayerManager.start()
                    withTimeout(10_000) { PlayerManager.progress.first { it >= 2300 } }
                    assertFalse(PlayerManager.pause.value)
                } finally {
                    PlayerManager.clearPlayList()
                }
            }
            instrumentation.runOnMainSync {
                assertTrue(activity is MainActivity && !activity.isFinishing && activity.window.decorView.isShown)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            track.delete()
        }
    }
}
