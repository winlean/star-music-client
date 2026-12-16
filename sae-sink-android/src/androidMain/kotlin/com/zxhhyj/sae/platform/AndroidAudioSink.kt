package com.zxhhyj.sae.platform

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.zxhhyj.sae.platform.audio.Pcm16SinkFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import com.zxhhyj.sae.platform.audio.PcmSink

class AndroidAudioSinkFactory : Pcm16SinkFactory {
    override val format = PcmFormat(44_100, 2)

    override fun open(onFailure: (Throwable) -> Unit): PcmSink<ShortArray> = AndroidAudioSink(format)
}

private class AndroidAudioSink(override val format: PcmFormat) : PcmSink<ShortArray> {
    private val track = openTrack()
    private var samplesWritten = 0L
    private var started = false
    private var closed = false

    override val progressFrames: Long get() = samplesWritten / format.channels

    override fun start() {
        if (started) return
        track.play()
        started = true
    }

    override fun pause() {
        if (!started) return
        track.pause()
        started = false
    }

    override fun write(buffer: ShortArray, offsetSamples: Int, sampleCount: Int): Int {
        val written = track.write(buffer, offsetSamples, sampleCount, AudioTrack.WRITE_NON_BLOCKING)
        check(written >= 0) { "AudioTrack write failed: $written" }
        samplesWritten += written
        return written
    }

    override fun isDrained(): Boolean = (track.playbackHeadPosition - progressFrames.toInt()) >= 0

    override fun close() {
        if (closed) return
        closed = true
        runCatching { track.pause() }
        runCatching { track.flush() }
        track.release()
    }

    private fun openTrack(): AudioTrack {
        val channelMask = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuffer = AudioTrack.getMinBufferSize(format.sampleRate, channelMask, encoding).coerceAtLeast(16 * 1024)
        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(format.sampleRate)
                .setChannelMask(channelMask)
                .setEncoding(encoding)
                .build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuffer)
            .build()
        if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
            audioTrack.release()
            error("AudioTrack initialization failed")
        }
        return audioTrack
    }
}
