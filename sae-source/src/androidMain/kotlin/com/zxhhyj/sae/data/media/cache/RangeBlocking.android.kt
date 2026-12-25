package com.zxhhyj.sae.data.media.cache

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking

internal actual fun <T> runRangeBlocking(block: suspend CoroutineScope.() -> T): T =
    runBlocking(block = block)
