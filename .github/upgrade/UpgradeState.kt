package com.zxhhyj.music

import com.zxhhyj.music.app.flushPendingWrites
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.domain.library.CloudTrackDownloader
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.PlaylistController
import com.zxhhyj.music.domain.library.TrackDownloadResult
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

// Shared only by the two disposable upgrade harnesses. Neither build ships this code.
internal object UpgradeState {
    const val origin = "http://127.0.0.1:18081"
    private const val email = "a@example.test"
    private const val playlist = "升级 · Keep me"
    private val track get() = MediaLibraryController.currentCatalog.songs.single { it.songName == "CloudAlpha" }

    suspend fun login() {
        check(AuthController.user == null)
        SettingsController.AgreePrivacyPolicy = true
        SettingsController.MusicServerUrl = origin
        check(AuthController.login(email, "MusicUiTest!2026"))
    }

    suspend fun seed(fixture: ByteArray) {
        MediaLibraryController.syncStarMusicCloud()
        val song = track
        val owner = checkNotNull(AuthController.user?.sub)
        val source = starMusicCloudSourceId(owner, origin)
        check(song.sourceId == source)
        SettingsController.EnableShowSoundQualityLabel = false
        SettingsController.EnableAutoPlayMusic = false
        SettingsController.EnablePlayMemory = true
        PlaylistController.create(playlist, listOf(song))
        val saved = CloudTrackDownloader(mediaHttpTransport).download(
            song.data, source, song.songName, song.mimeType, song.size,
        )
        check(saved is TrackDownloadResult.Saved) { "Seed download failed: $saved" }
        checkBytes(saved.location, fixture)
        DownloadedTrackRegistry.record(
            cacheKey = song.storageKey(), location = saved.location, size = song.size,
            songName = song.songName, sourceId = source, itemKey = song.data,
            ownerUserId = owner, serverUrl = origin, mimeType = song.mimeType,
        )
        PlayerManager.install(listOf(song), 0)
        withTimeout(20_000L) {
            while (SettingsController.PlayMemory?.songRefs?.singleOrNull()?.itemKey != song.data) delay(100)
        }
        flushPendingWrites()
    }

    private fun checkBytes(location: String, fixture: ByteArray) {
        val bytes = SystemFileSystem.source(Path(location)).buffered().use { it.readByteArray() }
        check(bytes.contentEquals(fixture)) { "Downloaded audio changed" }
    }

    // Called after cold start. Do not repair state by logging in or populating the queue.
    suspend fun verify(fixture: ByteArray) {
        check(SettingsController.MusicServerUrl == origin && StarMusicAuthRepository.sessionServerUrl == origin)
        check(SettingsController.AgreePrivacyPolicy && !SettingsController.EnableShowSoundQualityLabel)
        val owner = checkNotNull(AuthController.user)
        check(owner.email == email)
        val source = starMusicCloudSourceId(owner.sub, origin)
        val song = track
        check(song.sourceId == source)
        val keys = PlaylistController.playList.single { it.name == playlist }.songDataList
        check(keys == listOf(song.storageKey())) { "Playlist changed" }
        val download = DownloadedTrackRegistry.visibleTo(source).single()
        check(download.itemKey == song.data && download.ownerUserId == owner.sub)
        checkBytes(download.location, fixture)
        val ref = PlayerManager.currentQueue.value.single().ref
        check(ref.sourceId == source && ref.itemKey == song.data && PlayerManager.index.value == 0)
        check(PlayerManager.pause.value)
        val playback = MediaLibraryController.resolvePlayback(ref)
        check(playback is ProviderResult.Success && playback.value.uri == download.location)
        PlayerManager.start()
        withTimeout(45_000L) {
            while (PlayerManager.pause.value || PlayerManager.progress.value < 400 ||
                PlayerManager.currentSong.value?.data != song.data) delay(100)
        }
        PlayerManager.pause()
        withTimeout(10_000L) { while (!PlayerManager.pause.value) delay(100) }
    }
}
