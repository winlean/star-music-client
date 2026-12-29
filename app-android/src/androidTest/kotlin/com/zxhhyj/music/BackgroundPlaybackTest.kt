package com.zxhhyj.music

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.service.StarMusicService
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.mediaLibrary
import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue

/** Runs only on the dedicated emulator, since Home and sleep affect the whole device. */
class BackgroundPlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val power = checkNotNull(context.getSystemService(PowerManager::class.java))
    private val keyguard = checkNotNull(context.getSystemService(KeyguardManager::class.java))
    private val notifications = checkNotNull(context.getSystemService(NotificationManager::class.java))

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }

    private fun notification() = notifications.activeNotifications.singleOrNull {
        it.notification.channelId == "media_notification_channel"
    }?.notification

    private fun action(name: String) = notification()?.actions?.singleOrNull { it.title.toString() == name }

    private suspend fun await(label: String, ready: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 20_000
        while (!ready()) {
            check(SystemClock.elapsedRealtime() < end) {
                "Timeout: $label, interactive=${power.isInteractive}, locked=${keyguard.isKeyguardLocked}, " +
                    "song=${PlayerManager.currentSong.value?.songName}, progress=${PlayerManager.progress.value}, " +
                    "paused=${PlayerManager.pause.value}, service=${StarMusicService.isServiceAlive}"
            }
            delay(150)
        }
        Log.i(TAG, "$label progress=${PlayerManager.progress.value}")
    }

    private fun wake() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
    }

    @Test
    fun backgroundLockScreenControlsAndAutoAdvance() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("backgroundPlayback") == "true")
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { withTimeout(30_000) { AppInitializer.awaitPlaybackReady() } }
        val consent = SettingsController.AgreePrivacyPolicy
        instrumentation.runOnMainSync { SettingsController.AgreePrivacyPolicy = true }
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        val tracks = listOf("CloudAlpha", "CloudBeta").map { File(context.cacheDir, "$it.flac") }
        try {
            runBlocking {
                val songs = tracks.map { file ->
                    instrumentation.context.assets.open(file.name).use { input ->
                        file.outputStream().use { input.copyTo(it) }
                    }
                    checkNotNull(mediaLibrary.readSong(file.absolutePath, id = null))
                        .copy(songName = file.nameWithoutExtension, artistName = "UI test")
                }
                PlayerManager.play(songs, 0)
                await("foreground notification") {
                    StarMusicService.isServiceAlive && PlayerManager.progress.value >= 300 &&
                        notification()?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() == "CloudAlpha" &&
                        action("PAUSE") != null
                }
                val media = checkNotNull(notification())
                check(media.flags and Notification.FLAG_FOREGROUND_SERVICE != 0)
                check(media.visibility == Notification.VISIBILITY_PUBLIC)
                @Suppress("DEPRECATION")
                val token = checkNotNull(media.extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION))
                val controller = MediaController(context, token)
                check(controller.packageName == context.packageName)
                fun playing(title: String): Boolean =
                    controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) == title &&
                        controller.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) == "UI test" &&
                        controller.playbackState?.state == PlaybackState.STATE_PLAYING &&
                        PlayerManager.currentSong.value?.songName == title && !PlayerManager.pause.value &&
                        PlayerManager.progress.value >= 300
                await("media session metadata") { playing("CloudAlpha") }
                shell("input keyevent KEYCODE_HOME")
                await("activity in background") { !activity.hasWindowFocus() }
                val home = PlayerManager.progress.value
                await("background playing") { playing("CloudAlpha") && PlayerManager.progress.value >= home + 1200 }
                shell("input keyevent KEYCODE_SLEEP")
                fun locked() = !power.isInteractive && keyguard.isKeyguardLocked
                await("screen off and keyguard locked") { locked() }
                val start = PlayerManager.progress.value
                repeat(6) {
                    delay(5000)
                    check(locked() && playing("CloudAlpha") && StarMusicService.isServiceAlive)
                }
                check(PlayerManager.progress.value >= start + 25_000)
                Log.i(TAG, "30s locked playback $start -> ${PlayerManager.progress.value}")

                checkNotNull(action("PAUSE")).actionIntent.send()
                await("notification pause") {
                    PlayerManager.pause.value && controller.playbackState?.state == PlaybackState.STATE_PAUSED &&
                        action("PLAY") != null
                }
                val paused = PlayerManager.progress.value
                delay(1500)
                check(kotlin.math.abs(PlayerManager.progress.value - paused) <= 200 && locked())
                checkNotNull(action("PLAY")).actionIntent.send()
                await("notification resume") { playing("CloudAlpha") && PlayerManager.progress.value > paused + 900 }
                shell("input keyevent KEYCODE_MEDIA_NEXT")
                await("system next key") { playing("CloudBeta") && PlayerManager.progress.value < 15_000 }
                controller.transportControls.seekTo(60_000)
                await("media session seek") { playing("CloudBeta") && PlayerManager.progress.value >= 59_000 }
                await("automatic next while locked") { playing("CloudAlpha") && PlayerManager.progress.value < 15_000 }
                check(locked())
                wake()
                shell("am start -n ${context.packageName}/${MainActivity::class.java.name}")
                await("returned to original activity") {
                    activity.hasWindowFocus() && !keyguard.isKeyguardLocked && playing("CloudAlpha")
                }
                controller.transportControls.stop()
                await("stopped and notification removed") {
                    PlayerManager.pause.value && !StarMusicService.isServiceAlive && notification() == null
                }
            }
        } catch (error: Throwable) {
            for (cmd in listOf("dumpsys media_session", "dumpsys activity services ${context.packageName}", "dumpsys power")) {
                runCatching { shell(cmd).take(16000).chunked(3000).forEach { Log.e(TAG, it) } }
            }
            throw error
        } finally {
            wake()
            PlayerManager.clearPlayList()
            instrumentation.runOnMainSync {
                activity.finish()
                SettingsController.AgreePrivacyPolicy = consent
            }
            tracks.forEach { it.delete() }
        }
    }

    private companion object { const val TAG = "BackgroundPlayback" }
}
