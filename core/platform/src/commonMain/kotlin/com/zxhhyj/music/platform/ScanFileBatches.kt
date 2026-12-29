package com.zxhhyj.music.platform

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException

private const val SCAN_BATCH_SIZE = 16

/** Borrowed descriptors are valid only inside the synchronous bridge callback. */
internal suspend fun withScanFileBatches(
    uris: List<String>,
    open: suspend (List<String>, (List<Int>) -> Unit) -> Boolean,
    duplicate: (Int) -> Int,
    release: (Int) -> Unit,
    read: suspend (offset: Int, paths: List<String?>) -> Unit,
) {
    for (offset in uris.indices step SCAN_BATCH_SIZE) {
        currentCoroutineContext().ensureActive()
        val batch = uris.subList(offset, minOf(offset + SCAN_BATCH_SIZE, uris.size))
        val owned = IntArray(batch.size) { -1 }
        var captured = false
        try {
            val delivered = open(batch) { borrowed ->
                if (captured || borrowed.size != batch.size) throw IOException("Invalid scan batch response")
                borrowed.forEachIndexed { index, fd ->
                    if (fd >= 0) {
                        owned[index] = duplicate(fd)
                        if (owned[index] < 0) throw IOException("Unable to retain scan file")
                    }
                }
                captured = true
            }
            if (!delivered || !captured) throw IOException("Unable to open scan batch")
            currentCoroutineContext().ensureActive()
            read(offset, owned.map { if (it < 0) null else "/proc/self/fd/$it" })
        } finally {
            owned.forEach { if (it >= 0) release(it) }
        }
    }
}
