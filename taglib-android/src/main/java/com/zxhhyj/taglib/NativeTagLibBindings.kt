package com.zxhhyj.taglib

object NativeTagLibBindings {
    val loadFailure: Throwable? by lazy {
        try {
            System.loadLibrary("taglib_bridge_jni")
            null
        } catch (error: LinkageError) {
            error
        } catch (error: Exception) {
            error
        }
    }

    @JvmStatic
    external fun versionNative(): String

    @JvmStatic
    external fun readNative(path: String?, fileName: String, bytes: ByteArray?): ByteArray?

    @JvmStatic
    external fun writePathNative(path: String, patchJson: String): ByteArray?

    @JvmStatic
    external fun writeMemoryNative(fileName: String, bytes: ByteArray, patchJson: String): ByteArray?
}
