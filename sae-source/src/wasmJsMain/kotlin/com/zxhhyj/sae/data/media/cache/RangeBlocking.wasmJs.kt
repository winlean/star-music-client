package com.zxhhyj.sae.data.media.cache

import kotlinx.coroutines.CoroutineScope

internal actual fun <T> runRangeBlocking(block: suspend CoroutineScope.() -> T): T =
    throw UnsupportedOperationException("Blocking range stream reads are not supported on WasmJS")
