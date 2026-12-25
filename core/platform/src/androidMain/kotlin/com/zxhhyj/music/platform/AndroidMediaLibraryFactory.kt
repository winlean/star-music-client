package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.cache.createAndroidMediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.http.createAndroidKtorHttpClient
import com.zxhhyj.sae.data.media.http.createAndroidMediaHttpTransport
import com.zxhhyj.sae.data.media.metadata.TagLibMetadataAdapter
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import io.ktor.client.HttpClient
import java.io.File
import com.zxhhyj.sae.platform.LocalMediaLibrary
import com.zxhhyj.sae.platform.LocalStoreProfiles
import com.zxhhyj.sae.platform.MediaLibrary

actual fun createMediaLibrary(): MediaLibrary = LocalMediaLibrary(
    context = AndroidPlatform.application,
    metadataReader = TagLibMetadataAdapter,
    coverCacheDirectory = { File(coverFilesDirPath) },
)

actual val platformLocalStoreCapabilities: Set<LocalStoreCapability> get() = LocalStoreProfiles.android

actual fun createPlatformHttpClient(): HttpClient = createAndroidKtorHttpClient()

actual fun createMediaHttpTransport(): MediaHttpTransport =
    createAndroidMediaHttpTransport(platformHttpClient)

actual fun createMediaDataSource(http: MediaHttpTransport): MediaDataSource =
    createAndroidMediaDataSource(
        File(AndroidPlatform.application.cacheDir, PLAYBACK_CACHE_DIR_NAME),
        http,
    )
