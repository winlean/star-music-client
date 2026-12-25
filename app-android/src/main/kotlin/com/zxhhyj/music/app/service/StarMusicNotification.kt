package com.zxhhyj.music.app.service

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.media.session.MediaButtonReceiver
import com.zxhhyj.music.R
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.app.service.notification.BitmapUtils
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.buffered
import kotlinx.io.readByteArray

/**
 * 媒体通知（原样移植）。
 *
 * 通知的小图标 / 按钮图标仍是 Android 专属资源，位于 `app/src/androidMain/res/drawable/`
 * （`ic_notification` / `ic_play` / `ic_pause` / `ic_skip_next` / `ic_skip_previous` /
 * `ic_clear`），所以这里继续使用 `R.drawable.*`。
 */
open class StarMusicNotification private constructor(
    private val context: Context,
    private val sessionCompat: MediaSessionCompat
) {

    class Builder(context: Context, sessionCompat: MediaSessionCompat) :
        StarMusicNotification(context, sessionCompat)

    private val metadata = MediaMetadataCompat.Builder()

    private val notificationCompat = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)

    private var playing = false

    private var position = 0

    private var playbackSpeed = 1f

    private val coverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var coverJob: Job? = null

    private var coverVersion = 0L

    private var lastCoverUrl: String? = null

    @Volatile
    private var onCoverUpdated: (() -> Unit)? = null

    private val skipPrevious =
        NotificationCompat.Action(
            R.drawable.ic_skip_previous,
            "SKIP_TO_PREVIOUS",
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                context,
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            )
        )
    private val pause =
        NotificationCompat.Action(
            R.drawable.ic_pause,
            "PAUSE",
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                context,
                PlaybackStateCompat.ACTION_PAUSE
            )
        )
    private val play =
        NotificationCompat.Action(
            R.drawable.ic_play,
            "PLAY",
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                context,
                PlaybackStateCompat.ACTION_PLAY
            )
        )
    private val skipNext =
        NotificationCompat.Action(
            R.drawable.ic_skip_next,
            "NEXT",
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                context,
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            )
        )

    private val stop =
        NotificationCompat.Action(
            R.drawable.ic_clear,
            "STOP",
            MediaButtonReceiver.buildMediaButtonPendingIntent(
                context,
                PlaybackStateCompat.ACTION_STOP
            )
        )

    init {
        notificationCompat.apply {
            // 隐藏通知的时间戳
            setShowWhen(false)
            // 将通知归类为服务类别
            setCategory(Notification.CATEGORY_SERVICE)
            // 设置通知的小图标
            setSmallIcon(R.drawable.ic_notification)
                .setStyle(
                    androidx.media.app.NotificationCompat.MediaStyle()
                        // 显示取消按钮
                        .setShowCancelButton(true)
                        // 设置取消按钮的操作为停止
                        .setCancelButtonIntent(
                            MediaButtonReceiver.buildMediaButtonPendingIntent(
                                context,
                                PlaybackStateCompat.ACTION_STOP
                            )
                        )
                        // 在紧凑视图中显示的操作按钮
                        .setShowActionsInCompactView(0, 1, 2, 3)
                        // 设置媒体会话
                        .setMediaSession(sessionCompat.sessionToken)
                )
            // 点击通知时启动媒体会话的活动
            setContentIntent(sessionCompat.controller.sessionActivity)
            // 在通知被滑动删除时停止服务
            setDeleteIntent(
                MediaButtonReceiver.buildMediaButtonPendingIntent(
                    context,
                    PlaybackStateCompat.ACTION_STOP
                )
            )
            // 在锁屏界面上显示媒体控制按钮
            setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        }
    }

    // 通知/媒体元数据由多个协程（currentSong / duration / progress / pause）并发更新，
    // 而 MediaMetadataCompat.Builder 与 PlaybackStateCompat.Builder 内部是可变 Bundle/ArrayMap；
    // 不加锁时 build() 遍历与 putLong() 写入会并发触发 ConcurrentModificationException。
    // Metadata and playback state are updated from several coroutines; the builders wrap mutable
    // Bundles/ArrayMaps, so build() iterating while another thread puts raises CME. Serialize them.
    @Synchronized
    fun build(): Notification {
        notificationCompat.clearActions()
        // 根据当前的播放状态添加不同的按钮
        listOf(
            skipPrevious,
            if (playing) play else pause,
            skipNext
        ).forEach {
            notificationCompat.addAction(it)
        }
        // Android 12 及以上版本支持停止操作
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            notificationCompat.addAction(stop)
        }
        return notificationCompat.build()
    }

    fun setOnCoverUpdatedListener(listener: (() -> Unit)?) {
        onCoverUpdated = listener
    }

    fun release() {
        coverJob?.cancel()
        coverJob = null
        coverScope.cancel()
        onCoverUpdated = null
    }

    @Synchronized
    fun setSongBean(songBean: SongBean) {
        metadata
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, songBean.songName)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, songBean.artistName)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, songBean.albumName)

        songBean.duration?.let {
            metadata.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, it)
        }

        notificationCompat.setContentTitle(songBean.songName)
        notificationCompat.setContentText(songBean.artistName)

        val coverUrl = songBean.coverUrl?.takeIf { it.isNotBlank() }
        if (coverUrl != lastCoverUrl) {
            lastCoverUrl = coverUrl
            val version = ++coverVersion
            coverJob?.cancel()
            coverJob = null
            if (coverUrl == null) {
                notificationCompat.setLargeIcon(null as Bitmap?)
                metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, null)
            } else if (coverUrl.startsWith("http://", ignoreCase = true) || coverUrl.startsWith("https://", ignoreCase = true)) {
                notificationCompat.setLargeIcon(null as Bitmap?)
                metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, null)
                coverJob = coverScope.launch {
                    val bitmap = loadHttpCoverBitmap(coverUrl) ?: return@launch
                    applyCoverIfCurrent(version, bitmap)
                }
            } else {
                val bitmap = loadCoverBitmap(coverUrl)
                if (bitmap != null) {
                    notificationCompat.setLargeIcon(bitmap)
                    metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap)
                } else {
                    notificationCompat.setLargeIcon(null as Bitmap?)
                    metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, null)
                }
            }
        }

        sessionCompat.setMetadata(metadata.build())
    }

    @Synchronized
    private fun applyCoverIfCurrent(version: Long, bitmap: Bitmap) {
        if (version != coverVersion) return
        notificationCompat.setLargeIcon(bitmap)
        metadata.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap)
        sessionCompat.setMetadata(metadata.build())
        onCoverUpdated?.invoke()
    }

    private suspend fun loadHttpCoverBitmap(coverUrl: String): Bitmap? = try {
        val buffer = Buffer()
        val bounded = object : RawSink {
            private var written = 0L
            override fun write(source: Buffer, byteCount: Long) {
                if (written + byteCount > MAX_COVER_BYTES) {
                    throw IOException("Notification cover exceeds size limit")
                }
                buffer.write(source, byteCount)
                written += byteCount
            }

            override fun flush() = Unit
            override fun close() = Unit
        }.buffered()
        val response = mediaHttpTransport.execute(
            MediaHttpRequest("GET", coverUrl, readTimeoutMs = 15_000L),
            bounded,
        )
        bounded.flush()
        if (response.status !in 200..299 || response.bytesReceived <= 0L) {
            null
        } else {
            val bytes = buffer.readByteArray()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let(BitmapUtils::compressBitmap)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    private fun loadCoverBitmap(coverUrl: String): Bitmap? = runCatching {
        val raw = when {
            coverUrl.startsWith("data:", ignoreCase = true) -> {
                val comma = coverUrl.indexOf(',')
                if (comma < 0) return@runCatching null
                val bytes = Base64.decode(coverUrl.substring(comma + 1), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            coverUrl.startsWith("file:", ignoreCase = true) || coverUrl.startsWith("content:", ignoreCase = true) -> {
                context.contentResolver?.openInputStream(Uri.parse(coverUrl))?.use {
                    BitmapFactory.decodeStream(it)
                }
            }
            else -> {
                context.contentResolver?.openInputStream(File(coverUrl).toUri())?.use {
                    BitmapFactory.decodeStream(it)
                }
            }
        } ?: return@runCatching null
        BitmapUtils.compressBitmap(raw)
    }.getOrNull()

    @Synchronized
    fun setPlaying(playing: Boolean, speed: Float = playbackSpeed) {
        this.playing = playing
        this.playbackSpeed = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
        sessionCompat.setPlaybackState(
            PlaybackStateBuilder.setState(
                if (playing) PlaybackStateCompat.STATE_PAUSED else PlaybackStateCompat.STATE_PLAYING,
                position.toLong(),
                if (playing) 0F else this.playbackSpeed,
            ).build()
        )
    }

    @Synchronized
    fun setPosition(position: Int, speed: Float = playbackSpeed) {
        this.position = position
        this.playbackSpeed = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
        sessionCompat.setPlaybackState(
            PlaybackStateBuilder.setState(
                if (playing) PlaybackStateCompat.STATE_PAUSED else PlaybackStateCompat.STATE_PLAYING,
                position.toLong(),
                if (playing) 0F else this.playbackSpeed,
            ).build()
        )
    }

    @Synchronized
    fun setDuration(duration: Long) {
        metadata.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, duration)
        sessionCompat.setMetadata(metadata.build())
    }

    companion object {

        private const val NOTIFICATION_CHANNEL_ID = "media_notification_channel"
        private const val MAX_COVER_BYTES = 10L * 1024L * 1024L

        private val PlaybackStateBuilder = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_SEEK_TO or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackStateCompat.ACTION_STOP or
                        PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE
            )

        fun createChannel(context: Context): NotificationManagerCompat {
            val notificationManager = NotificationManagerCompat.from(context)
            val channel = NotificationChannelCompat.Builder(
                NOTIFICATION_CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_LOW
            ).apply {
                setName(context.getString(R.string.channel_name))
                setDescription(context.getString(R.string.channel_name))
                setVibrationEnabled(false)
                setShowBadge(false)
                setSound(null, null)
            }
            notificationManager.createNotificationChannel(channel.build())
            return notificationManager
        }
    }
}
