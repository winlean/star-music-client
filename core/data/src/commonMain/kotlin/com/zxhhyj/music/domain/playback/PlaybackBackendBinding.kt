package com.zxhhyj.music.domain.playback

import com.zxhhyj.sae.platform.MusicPlayer

/** 由平台清单设置一次；`:core` 的门面通过它惰性创建播放器，从而不需要依赖任何平台实现。 / Installed once by the platform manifest; the `:core` facade creates the player lazily through it, so it never depends on a platform implementation. */
object PlaybackBackendBinding {
    private var factory: (() -> MusicPlayer)? = null

    fun install(create: () -> MusicPlayer) {
        check(factory == null) { "Playback backend is already installed" }
        factory = create
    }

    fun create(): MusicPlayer = checkNotNull(factory) { "Playback backend has not been installed" }.invoke()
}
