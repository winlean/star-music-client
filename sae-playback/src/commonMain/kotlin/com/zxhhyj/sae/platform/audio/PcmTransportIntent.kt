package com.zxhhyj.sae.platform.audio

/** 由音频循环独占的播放意图与加载代次，彼此独立。 / Audio-loop-owned play intent and load generation are independent. */
class PcmTransportIntent {
    var playing: Boolean = false
        private set
    private var lastRequestId = 0L
    private var pendingRequestId: Long? = null

    val isLoading: Boolean get() = pendingRequestId != null

    fun setPlaying(enabled: Boolean) {
        playing = enabled
    }

    fun beginLoad(): Long = (++lastRequestId).also { pendingRequestId = it }

    /** 旧请求既不能替换新曲，也不能改变最新的播放意图。 / Stale requests can neither replace the track nor change the latest play intent. */
    fun finishLoad(requestId: Long): Boolean {
        if (pendingRequestId != requestId) return false
        pendingRequestId = null
        return true
    }

    fun stop() {
        playing = false
        pendingRequestId = null
    }
}
