package com.zxhhyj.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.ui.feature.NativeUploadSource
import com.zxhhyj.music.ui.feature.executeNativeCloudUpload
import kotlinx.coroutines.withTimeout
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

@Composable
internal fun OniroTestContent() {
    LaunchedEffect(Unit) {
        val root = "/data/storage/el2/base/files"
        SystemFileSystem.createDirectories(Path(root))
        val result = try {
            withTimeout(240_000L) {
                AppInitializer.awaitPlaybackReady()
                UpgradeState.login()
                val bytes = cloudAudioFixture("CloudAlpha")
                val file = object : NativeUploadSource {
                    override val fileName = "CloudAlpha.flac"
                    override val sizeBytes = bytes.size.toLong()
                    private var position = 0
                    override suspend fun read(buffer: ByteArray): Int {
                        val count = minOf(buffer.size, bytes.size - position)
                        bytes.copyInto(buffer, 0, position, position + count)
                        position += count
                        return count
                    }
                    override fun close() = Unit
                }
                StarMusicCloudApi.upload(UpgradeState.origin, StarMusicAuthRepository.sessionGeneration, file.sizeBytes) { url, auth ->
                    executeNativeCloudUpload(file, url, UpgradeState.origin, auth, "audio/flac")
                }
                UpgradeState.seed(bytes)
            }
            "seeded"
        } catch (error: Throwable) {
            "failed " + error.stackTraceToString().take(2000)
        }
        SystemFileSystem.sink(Path("$root/upgrade-seed.txt")).buffered().use { it.write(result.encodeToByteArray()) }
    }
}
