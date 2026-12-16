package com.zxhhyj.music.app.startup

import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory

/** 浏览器端不提供 Navidrome：不注册即不会出现在「添加音乐」里。 / The browser build never registers Navidrome. */
internal actual fun navidromeMediaSourceFactory(): MediaSourceProviderFactory? = null
