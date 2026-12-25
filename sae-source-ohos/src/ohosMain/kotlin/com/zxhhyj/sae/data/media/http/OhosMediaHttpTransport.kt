package com.zxhhyj.sae.data.media.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.curl.Curl

private const val OHOS_SYSTEM_CA_BUNDLE = "/etc/ssl/certs/cacert.pem"

fun createOhosKtorHttpClient(): HttpClient = createMediaHttpClient(Curl) {
    // OHOS 的 libcurl 不会自动使用系统 CA；显式指定系统 cacert.pem。
    caInfo = OHOS_SYSTEM_CA_BUNDLE
}

fun createOhosMediaHttpTransport(
    client: HttpClient = createOhosKtorHttpClient(),
): MediaHttpTransport = KtorMediaHttpTransport(client = client)
