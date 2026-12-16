package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.platform.MediaLibrary

expect fun createMediaLibrary(): MediaLibrary
expect val platformLocalStoreCapabilities: Set<LocalStoreCapability>
expect fun createMediaHttpTransport(): MediaHttpTransport
expect fun createMediaDataSource(http: MediaHttpTransport): MediaDataSource

val mediaHttpTransport: MediaHttpTransport by lazy { createMediaHttpTransport() }
val mediaDataSource: MediaDataSource by lazy { createMediaDataSource(mediaHttpTransport) }
