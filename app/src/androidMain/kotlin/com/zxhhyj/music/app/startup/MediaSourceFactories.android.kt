package com.zxhhyj.music.app.startup

import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.navidrome.NavidromeMediaSourceProviderFactory

internal actual fun navidromeMediaSourceFactory(): MediaSourceProviderFactory? =
    NavidromeMediaSourceProviderFactory { mediaHttpTransport }
