package com.zxhhyj.music.platform


internal fun loadFfmpegLibrary(): Throwable? =
    runCatching { System.loadLibrary("ffmpeg_bridge_jni") }.exceptionOrNull()
