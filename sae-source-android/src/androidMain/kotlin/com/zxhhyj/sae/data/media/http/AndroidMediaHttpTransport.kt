package com.zxhhyj.sae.data.media.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers

fun createAndroidKtorHttpClient(): HttpClient = createMediaHttpClient(OkHttp) {
    config {
        connectTimeout(DEFAULT_MEDIA_HTTP_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        readTimeout(DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }
}

fun createAndroidMediaHttpTransport(
    client: HttpClient = createAndroidKtorHttpClient(),
): MediaHttpTransport = KtorMediaHttpTransport(
    client = client,
    ioDispatcher = Dispatchers.IO,
)
