package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.io.files.Path

fun createAndroidMediaDataSource(cacheDirectory: File, http: MediaHttpTransport): MediaDataSource =
    FileMediaDataSource(
        http = http,
        cacheDirectory = Path(cacheDirectory.absolutePath),
        resolveLocalPath = { uri -> if (uri.startsWith("file:")) File(URI(uri)).absolutePath else File(uri).absolutePath },
        dispatcher = Dispatchers.IO,
        rangeFileFactory = { path -> AndroidRangeCacheFile(path) },
    )

private class AndroidRangeCacheFile(path: Path) : RangeCacheFile {
    private val file = RandomAccessFile(path.toString(), "rw")
    private var closed = false

    @Synchronized
    override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int {
        if (length == 0) return 0
        file.seek(offset)
        val read = file.read(buffer, 0, length)
        return if (read < 0) 0 else read
    }

    @Synchronized
    override fun writeAt(offset: Long, data: ByteArray, dataOffset: Int, length: Int) {
        if (length == 0) return
        file.seek(offset)
        file.write(data, dataOffset, length)
    }

    @Synchronized
    override fun flush() {
        if (!closed) file.fd.sync()
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        file.close()
    }
}
