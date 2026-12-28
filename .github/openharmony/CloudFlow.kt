package com.zxhhyj.music

import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.domain.library.CloudTrackDownloader
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.TrackDownloadResult
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.music.ui.feature.NativeUploadSource
import com.zxhhyj.music.ui.feature.executeNativeCloudUpload
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

// Compiled only into the disposable OpenHarmony test package.
private const val ORIGIN = "http://127.0.0.1:18081"
private val songs get() = MediaLibraryController.currentCatalog.songs

fun startCloudFlow() {
    MainScope().launch {
        val report = Path("/data/storage/el2/base/files/cloud-flow.txt")
        SystemFileSystem.createDirectories(Path("/data/storage/el2/base/files"))
        SystemFileSystem.sink(report).buffered().use { sink ->
            fun record(line: String) {
                sink.write((line + "\n").encodeToByteArray())
                sink.flush()
            }
            try {
                record("starting")
                withTimeout(480_000L) { runCloudFlow(::record) }
                record("passed")
            } catch (failure: Throwable) {
                record("failed " + failure.stackTraceToString().take(2000))
            }
        }
    }
}

private suspend fun login(email: String): String {
    check(SettingsController.MusicServerUrl == ORIGIN)
    check(AuthController.login(email, "MusicUiTest!2026")) { "Login failed: ${AuthController.error}" }
    check(StarMusicAuthRepository.sessionServerUrl == ORIGIN)
    check(AuthController.user?.email == email)
    MediaLibraryController.syncStarMusicCloud()
    return checkNotNull(AuthController.user?.sub)
}

private suspend fun awaitState(condition: () -> Boolean) {
    withTimeout(60_000L) {
        while (!condition()) delay(100)
    }
}

private suspend fun runCloudFlow(record: (String) -> Unit) {
    AppInitializer.awaitPlaybackReady()
    check(AuthController.user == null && songs.isEmpty())
    SettingsController.MusicServerUrl = ORIGIN
    SettingsController.AgreePrivacyPolicy = true
    record("ready")
    val owner = login("a@example.test")
    val source = starMusicCloudSourceId(owner, ORIGIN)
    record("login-a")

    // Supply the bytes normally returned by the system picker. Use the app's HTTP and SDK upload path.
    val bytes = cloudAudioFixture()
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
    val track = StarMusicCloudApi.upload(ORIGIN, StarMusicAuthRepository.sessionGeneration, file.sizeBytes) { url, auth ->
        executeNativeCloudUpload(file, url, ORIGIN, auth, "audio/flac")
    }
    record("uploaded")
    MediaLibraryController.syncStarMusicCloud()
    awaitState { songs.size == 1 }
    val song = songs.single()
    check(song.sourceId == source && song.songName == "CloudAlpha" && song.data == track.id)
    record("synced")
    PlayerManager.play(listOf(song), 0)
    awaitState { PlayerManager.currentSong.value?.data == song.data && !PlayerManager.pause.value &&
        PlayerManager.progress.value >= 200 }
    PlayerManager.pause()
    awaitState { PlayerManager.pause.value }
    record("played-and-paused")

    val saved = CloudTrackDownloader(mediaHttpTransport).download(
        song.data, source, song.songName, song.mimeType, song.size,
    )
    check(saved is TrackDownloadResult.Saved) { "Download failed: $saved" }
    val downloaded = SystemFileSystem.source(Path(saved.location)).buffered().use { it.readByteArray() }
    check(downloaded.contentEquals(bytes))
    DownloadedTrackRegistry.record(
        cacheKey = song.storageKey(), location = saved.location, size = song.size, songName = song.songName,
        sourceId = source, itemKey = song.data, ownerUserId = owner, serverUrl = ORIGIN, mimeType = song.mimeType,
    )
    record("download-verified")

    AuthController.logout()
    val other = login("b@example.test")
    check(other != owner)
    awaitState { songs.isEmpty() && PlayerManager.currentSong.value == null && PlayerManager.currentQueue.value.isEmpty() }
    check(DownloadedTrackRegistry.visibleTo(starMusicCloudSourceId(other, ORIGIN)).isEmpty())
    check(StarMusicCloudApi.tracks().tracks.isEmpty())
    record("isolated-b")
    AuthController.logout()
    check(login("a@example.test") == owner)
    awaitState { songs.singleOrNull()?.data == song.data }
    check(DownloadedTrackRegistry.visibleTo(source).single().location == saved.location)
    record("restored-a")
    check(MediaLibraryController.deleteFromSource(songs.single()) is ProviderResult.Success)
    MediaLibraryController.syncStarMusicCloud()
    awaitState { songs.isEmpty() }
    check(StarMusicCloudApi.tracks().tracks.isEmpty())
    AuthController.logout()
    record("deleted-and-logged-out")
}
