@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.taglib.nativebridge

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned

object OhosTagLibBindings {
    fun version(): String? = taglib_bridge_version()?.toKString()

    fun readPath(path: String): String? = takeJson(taglib_bridge_read_path(path))

    fun readMemory(fileName: String, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return bytes.usePinned { pinned ->
            takeJson(taglib_bridge_read_memory(fileName, pinned.addressOf(0).reinterpret(), bytes.size.convert()))
        }
    }

    fun writePath(path: String, patchJson: String): String? = takeJson(taglib_bridge_write_path(path, patchJson))

    fun writeMemory(fileName: String, bytes: ByteArray, patchJson: String): String? {
        if (bytes.isEmpty()) return null
        return bytes.usePinned { pinned ->
            takeJson(taglib_bridge_write_memory(fileName, pinned.addressOf(0).reinterpret(), bytes.size.convert(), patchJson))
        }
    }

    private fun takeJson(pointer: CPointer<ByteVar>?): String? = try {
        pointer?.toKString()
    } finally {
        taglib_bridge_free(pointer)
    }
}
