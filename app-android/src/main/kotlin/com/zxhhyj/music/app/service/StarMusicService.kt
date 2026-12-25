package com.zxhhyj.music.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaSession
import android.os.Build
import android.support.v4.media.session.MediaSessionCompat
import android.view.KeyEvent
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LifecycleService
import androidx.media.session.MediaButtonReceiver
import com.zxhhyj.music.MainActivity
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.music.data.settings.SettingRepository
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.sae.platform.audio.AudioBecomingNoisyManager
import com.zxhhyj.sae.platform.audio.AudioFocusUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 立即启动前台通知，等启动队列恢复后再连接播放器。 / Starts the foreground notification immediately and connects to playback after startup restores the queue. */
class StarMusicService : LifecycleService(), AudioFocusUtils.OnAudioFocusChangeListener {

    companion object {

        /**
         * 静态常量 NOTIFICATION_ID，用于标识通知的唯一 ID
         */
        private const val NOTIFICATION_ID = 12 + 13

        /**
         * 使用 Volatile 关键字修饰 isServiceAlive 变量，确保多线程环境下的可见性
         */
        @Volatile
        var isServiceAlive = false
            private set

        /**
         * 由 PlaybackServiceBridge 调用。
         *
         * 启动逻辑从 MainApplication 下沉到这里：MainApplication 在 :core，
         * 不该认识服务类；注册由 PlaybackServiceInitializer 完成。
         * Called through PlaybackServiceBridge. The start logic moved down from MainApplication,
         * which lives in :core and must not know the service class; registration is done by
         * PlaybackServiceInitializer.
         */
        fun start(context: Context) {
            if (isServiceAlive) return
            try {
                val intent = Intent(context, StarMusicService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: IllegalStateException) {
                PlatformLog.e("StarMusic", "Playback foreground service could not start", e)
            } catch (e: SecurityException) {
                PlatformLog.e("StarMusic", "Playback foreground service permission denied", e)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var connectionStarted = false
    private var playbackConnected = false
    private val pendingMediaButtons = ArrayDeque<Intent>()

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun refreshMediaNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            startForeground(NOTIFICATION_ID, mStarMusicNotification!!.build())
            if (PlayerManager.pause.value) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_DETACH)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(false)
                }
            }
        } else {
            mNotificationManager!!.notify(NOTIFICATION_ID, mStarMusicNotification!!.build())
        }
    }

    /**
     * 媒体会话
     */
    private var mMediaSession: MediaSessionCompat? = null

    /**
     * 通知管理器
     */
    private var mNotificationManager: NotificationManagerCompat? = null

    /**
     * 媒体通知
     */
    private var mStarMusicNotification: StarMusicNotification? = null

    /** 临时失去音频焦点导致的暂停：保留焦点等待系统回调恢复，避免在 pause 流里误放弃焦点。 */
    @Volatile
    private var pausedByTransientLoss = false

    /**
     * 音频输出切换为扬声器（如拔出耳机）时的监听管理器
     */
    private var mAudioBecomingNoisyManager: AudioBecomingNoisyManager? = null

    /**
     * 管理音频焦点
     */
    private val mAudioFocusUtils by lazy { AudioFocusUtils(this, this) }

    init {
        // 将 isServiceAlive 设置为 true，表示服务已启动
        isServiceAlive = true
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        pendingMediaButtons.clear()
        mAudioBecomingNoisyManager?.setEnabled(false)
        mAudioBecomingNoisyManager = null
        mStarMusicNotification?.release()
        SaeRuntime.setAudioDucking(false)
        mAudioFocusUtils.abandonAudioFocus() // 放弃音频焦点
        mMediaSession?.apply {
            isActive = false // 设置媒体会话为非活动状态
            release() // 释放媒体会话资源
        }
        isServiceAlive = false // 将 isServiceAlive 设置为 false，表示服务已停止
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = mMediaSession ?: createMediaSession()
        if (playbackConnected) {
            MediaButtonReceiver.handleIntent(session, intent)
        } else {
            if (intent?.action == Intent.ACTION_MEDIA_BUTTON) pendingMediaButtons.addLast(intent)
            if (!connectionStarted) {
                connectionStarted = true
                serviceScope.launch(Dispatchers.Main.immediate) {
                    try {
                        AppInitializer.awaitPlaybackReady()
                        connectPlayback(session)
                    } catch (e: CancellationException) {
                        if (isActive) stopSelf()
                        throw e
                    } catch (e: Exception) {
                        PlatformLog.e("PlaybackService", "Could not connect to playback", e)
                        stopSelf()
                    }
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** 在等待应用启动前完成系统前台服务时限。 / Meets the system foreground-service deadline before waiting for app startup. */
    private fun createMediaSession(): MediaSessionCompat {
        mNotificationManager = StarMusicNotification.createChannel(this)
        val session = MediaSessionCompat.fromMediaSession(this, MediaSession(this, packageName)).apply {
            setSessionActivity(
                PendingIntent.getActivity(
                    this@StarMusicService,
                    0,
                    Intent(this@StarMusicService, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }
        mMediaSession = session
        val notification = StarMusicNotification.Builder(this, session).apply {
            setOnCoverUpdatedListener { refreshMediaNotifications() }
        }
        mStarMusicNotification = notification
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForeground(NOTIFICATION_ID, notification.build())
        }
        return session
    }

    /** 在主线程一次连接并按序补发媒体键。 / Connects once on the main thread and replays buffered media buttons in order. */
    private fun connectPlayback(session: MediaSessionCompat) {
        session.setCallback(MediaSessionCallback())
        session.isActive = true
        playbackConnected = true
        val audioBecomingNoisyManager = AudioBecomingNoisyManager(this) {
            val wasPausedByTransientLoss = pausedByTransientLoss
            pausedByTransientLoss = false
            SaeRuntime.setAudioDucking(false)
            PlayerManager.pause()
            if (wasPausedByTransientLoss && PlayerManager.pause.value) {
                mAudioFocusUtils.abandonAudioFocus()
            }
        }
        audioBecomingNoisyManager.setEnabled(true)
        mAudioBecomingNoisyManager = audioBecomingNoisyManager
        while (pendingMediaButtons.isNotEmpty()) {
            MediaButtonReceiver.handleIntent(session, pendingMediaButtons.removeFirst())
        }

        PlayerManager.currentSong.onEach {
            if (it != null) {
                mStarMusicNotification?.setSongBean(it)
                refreshMediaNotifications()
            }
        }.launchIn(serviceScope)
        PlayerManager.progress.onEach {
            mStarMusicNotification?.setPosition(it, SettingRepository.PlaybackSpeed.coerceIn(0.5f, 4f))
        }.launchIn(serviceScope)
        PlayerManager.duration.onEach {
            mStarMusicNotification?.setDuration(it.toLong())
        }.launchIn(serviceScope)
        snapshotFlow { SettingRepository.EnableIsPlayingWithOtherApps }
            .distinctUntilChanged()
            .onEach { allowConcurrent ->
                if (allowConcurrent) {
                    pausedByTransientLoss = false
                    SaeRuntime.setAudioDucking(false)
                    mAudioFocusUtils.abandonAudioFocus()
                }
            }
            .launchIn(serviceScope)
        PlayerManager.pause.onEach { paused ->
            mStarMusicNotification?.setPlaying(paused, SettingRepository.PlaybackSpeed.coerceIn(0.5f, 4f))
            refreshMediaNotifications()

            if (!paused) {
                pausedByTransientLoss = false
                SaeRuntime.setAudioDucking(false)
                if (SettingRepository.EnableIsPlayingWithOtherApps) {
                    mAudioFocusUtils.abandonAudioFocus()
                } else {
                    when (val result = mAudioFocusUtils.requestAudioFocus(AudioManager.AUDIOFOCUS_GAIN)) {
                        AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> Unit
                        AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                            pausedByTransientLoss = true
                            PlayerManager.pause()
                            PlatformLog.d("StarMusicService", "Audio focus delayed; pausing until granted")
                        }
                        else -> {
                            PlayerManager.pause()
                            PlatformLog.d("StarMusicService", "Audio focus request failed: $result")
                        }
                    }
                }
            } else {
                SaeRuntime.setAudioDucking(false)
                if (!pausedByTransientLoss) {
                    mAudioFocusUtils.abandonAudioFocus()
                }
            }
        }.launchIn(serviceScope)
        // 索引是引擎的同步状态，避免把异步歌单投影的初始 null 当作清空。 / Use the engine index rather than mistaking the async playlist projection's initial null for an empty queue.
        PlayerManager.index.onEach { index ->
            if (index < 0 && PlayerManager.index.value < 0) stopSelf()
        }.launchIn(serviceScope)
    }

    /**
     * 监听 MediaSessionCallback 事件
     */
    inner class MediaSessionCallback : MediaSessionCompat.Callback() {
        override fun onSeekTo(pos: Long) {
            super.onSeekTo(pos)
            PlayerManager.seekTo(pos.toInt())
        }

        override fun onPlay() {
            super.onPlay()
            PlayerManager.start()
        }

        override fun onPause() {
            super.onPause()
            PlayerManager.pause()
        }

        override fun onSkipToPrevious() {
            super.onSkipToPrevious()
            PlayerManager.skipToPrevious()
        }

        override fun onSkipToNext() {
            super.onSkipToNext()
            PlayerManager.skipToNext()
        }

        override fun onStop() {
            super.onStop()
            PlayerManager.pause()
            mNotificationManager?.cancelAll()
            stopSelf()
        }

        override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
            val action = mediaButtonEvent.action
            if (Intent.ACTION_MEDIA_BUTTON == action) {
                val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mediaButtonEvent.getParcelableExtra(
                        Intent.EXTRA_KEY_EVENT,
                        KeyEvent::class.java
                    )
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonEvent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN) {
                    // 处理媒体按钮按下事件
                    when (keyEvent.keyCode) {

                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                            when (keyEvent.repeatCount) {
                                0 -> {
                                    if (PlayerManager.pause.value) {
                                        PlayerManager.start()
                                    } else {
                                        PlayerManager.pause()
                                    }
                                }

                                1 -> {
                                    PlayerManager.skipToNext()
                                }

                                2 -> {
                                    PlayerManager.skipToPrevious()
                                }
                            }
                        }

                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            PlayerManager.start()
                        }

                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            PlayerManager.pause()
                        }

                        KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            PlayerManager.skipToNext()
                        }

                        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                            PlayerManager.skipToPrevious()
                        }

                        KeyEvent.KEYCODE_MEDIA_STOP -> {
                            PlayerManager.pause()
                            mNotificationManager!!.cancelAll()
                            stopSelf()
                        }
                    }
                }
            }
            return true
        }
    }

    override fun onLoss() {
        pausedByTransientLoss = false
        SaeRuntime.setAudioDucking(false)
        if (!SettingRepository.EnableIsPlayingWithOtherApps) {
            PlayerManager.pause()
        }
    }

    override fun onLossTransient() {
        SaeRuntime.setAudioDucking(false)
        if (!SettingRepository.EnableIsPlayingWithOtherApps && !PlayerManager.pause.value) {
            pausedByTransientLoss = true
            PlayerManager.pause()
        }
    }

    override fun onLossTransientCanDuck() {
        if (!SettingRepository.EnableIsPlayingWithOtherApps && !PlayerManager.pause.value) {
            SaeRuntime.setAudioDucking(true)
        }
    }

    override fun onGain(lossTransient: Boolean, lossTransientCanDuck: Boolean) {
        if (lossTransientCanDuck || SaeRuntime.audioDuckFactor != 1f) {
            SaeRuntime.setAudioDucking(false)
        }
        if (lossTransient && pausedByTransientLoss) {
            pausedByTransientLoss = false
            PlayerManager.start()
        }
    }
}
