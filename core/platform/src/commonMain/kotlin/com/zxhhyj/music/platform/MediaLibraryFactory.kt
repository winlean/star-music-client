package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.platform.MediaLibrary
import io.ktor.client.HttpClient

expect fun createMediaLibrary(): MediaLibrary
expect val platformLocalStoreCapabilities: Set<LocalStoreCapability>
expect fun createPlatformHttpClient(): HttpClient
expect fun createMediaHttpTransport(): MediaHttpTransport
expect fun createMediaDataSource(http: MediaHttpTransport): MediaDataSource

val platformHttpClient: HttpClient by lazy { createPlatformHttpClient() }
val mediaHttpTransport: MediaHttpTransport by lazy { createMediaHttpTransport() }
val mediaDataSource: MediaDataSource by lazy { createMediaDataSource(mediaHttpTransport) }
