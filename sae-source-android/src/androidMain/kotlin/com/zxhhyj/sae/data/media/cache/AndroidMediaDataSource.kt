package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import java.io.File
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.io.files.Path

fun createAndroidMediaDataSource(cacheDirectory: File, http: MediaHttpTransport): MediaDataSource =
    FileMediaDataSource(
        http = http,
        cacheDirectory = Path(cacheDirectory.absolutePath),
        resolveLocalPath = { uri -> if (uri.startsWith("file:")) File(URI(uri)).absolutePath else File(uri).absolutePath },
        dispatcher = Dispatchers.IO,
    )
