package com.zxhhyj.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSemanticsOwner
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.StarMusicAppContent
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.PlaylistController
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.platform.OhosUploadFileHandle
import com.zxhhyj.music.platform.OhosUploadPickResult
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.account
import com.zxhhyj.music.resources.close
import com.zxhhyj.music.resources.download_to_device
import com.zxhhyj.music.resources.library_empty_title
import com.zxhhyj.music.resources.next_track
import com.zxhhyj.music.resources.pause
import com.zxhhyj.music.ui.feature.cloudUploadInProgress
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import org.jetbrains.compose.resources.getString

private const val ORIGIN = "http://127.0.0.1:18081"
private const val FILES = "/data/storage/el2/base/files"
private val songs get() = MediaLibraryController.currentCatalog.songs
private val fixtures = listOf("CloudAlpha", "CloudBeta")
private var picks = 0

// Only the result of the native picker is substituted. The upload button, file
// adapter, network transport, quota refresh and automatic library sync are real.
internal fun pickCloudFixture(): OhosUploadPickResult {
    val title = fixtures[picks++]
    val bytes = cloudAudioFixture(title)
    return OhosUploadPickResult.Selected(object : OhosUploadFileHandle {
        override val fileName = "$title.flac"
        override val sizeBytes = bytes.size.toLong()
        private var position = 0
        override suspend fun read(buffer: ByteArray): Int {
            if (position == bytes.size) return -1
            val count = minOf(buffer.size, bytes.size - position)
            bytes.copyInto(buffer, 0, position, position + count)
            position += count
            return count
        }
        override fun close() = Unit
    })
}

// Compiled only in the disposable Actions test checkout.
@Composable
internal fun OniroTestContent() {
    val owner = LocalSemanticsOwner.current
    var ready by remember { mutableStateOf(false) }
    if (ready) StarMusicAppContent()
    LaunchedEffect(Unit) {
        SystemFileSystem.createDirectories(Path(FILES))
        SystemFileSystem.sink(Path("$FILES/cloud-flow.txt")).buffered().use { sink ->
            fun record(line: String) {
                sink.write((line + "\n").encodeToByteArray())
                sink.flush()
            }
            val controls = owner?.let { ComposeControls(it) }
            try {
                record("starting")
                withTimeout(900_000L) {
                    AppInitializer.awaitPlaybackReady()
                    UpgradeState.verify(cloudAudioFixture("CloudAlpha"))
                    record("upgrade-verified")
                    PlayerManager.clearPlayList()
                    val copy = DownloadedTrackRegistry.all().single()
                    check(DownloadedTrackRegistry.removeLocalCopy(copy.cacheKey))
                    PlaylistController.remove(PlaylistController.playList.single { it.name == "升级 · Keep me" })
                    check(MediaLibraryController.deleteFromSource(songs.single()) is ProviderResult.Success)
                    AuthController.logout()
                    withTimeout(30_000L) { while (songs.isNotEmpty()) delay(100) }
                    check(AuthController.user == null)
                    ready = true
                    checkNotNull(controls) { "Missing Compose semantics owner" }.runCloudFlow(::record)
                }
                record("passed")
            } catch (failure: Throwable) {
                record("failed " + failure.stackTraceToString().take(2000))
                if (controls != null) record(controls.describe())
            }
        }
    }
}

private suspend fun ComposeControls.openAccount() {
    clickTag("nav-settings")
    waitSelected("nav-settings")
    clickText(getString(Res.string.account))
    waitTag("account-list")
}

private suspend fun ComposeControls.showLibrary() {
    clickDescription("Back")
    waitGone("account-list")
    clickTag("nav-library")
    waitSelected("nav-library")
}

private suspend fun ComposeControls.login(email: String): String {
    check(SettingsController.MusicServerUrl == ORIGIN)
    fillLogin(email, "MusicUiTest!2026")
    clickTag("account-login")
    waitTag("account-logout")
    check(StarMusicAuthRepository.sessionServerUrl == ORIGIN)
    check(AuthController.user?.email == email)
    return checkNotNull(AuthController.user?.sub)
}

private suspend fun ComposeControls.logout() {
    clickTag("account-logout")
    waitTag("account-login")
    check(AuthController.user == null)
}

private suspend fun ComposeControls.waitPlaying(name: String) {
    await("playback progress for $name") {
        PlayerManager.currentSong.value?.songName == name && !PlayerManager.pause.value &&
            PlayerManager.progress.value >= 200
    }
}

private suspend fun ComposeControls.runCloudFlow(record: (String) -> Unit) {
    // Keep the page on screen until HDC captures it. Screenshots never drive a click.
    suspend fun capture(page: String) {
        delay(800)
        record("screen-$page")
        await("capture $page") { SystemFileSystem.exists(Path("$FILES/$page.ack")) }
    }

    val empty = getString(Res.string.library_empty_title)
    waitSelected("nav-library")
    waitText(empty)
    capture("library")
    clickTag("nav-settings")
    waitSelected("nav-settings")
    waitText(getString(Res.string.account))
    capture("more")
    clickText(getString(Res.string.account))
    waitTag("account-list")
    val owner = login("a@example.test")
    val source = starMusicCloudSourceId(owner, ORIGIN)
    record("login-a")

    for ((index, name) in fixtures.withIndex()) {
        scrollToUpload()
        clickTag("cloud-upload")
        await("upload $name and sync") { !cloudUploadInProgress && songs.any { it.songName == name } }
        check(picks == index + 1)
        record("uploaded-$name")
    }
    val names = songs.map { it.songName }
    check(names.sorted() == fixtures && songs.all { it.sourceId == source })
    val ids = songs.map { it.data }.toSet()
    check(ids.size == 2)
    showLibrary()
    for (name in names) waitText(name)
    capture("return")
    clickText(names.first())
    waitPlaying(names.first())
    record("playing")
    clickDescription(getString(Res.string.next_track))
    waitPlaying(names.last())
    record("next-track")
    clickDescription(getString(Res.string.pause))
    await("paused") { PlayerManager.pause.value }
    waitText(names.last())
    record("paused")

    clickSongMenu(names.first())
    waitTag("song-menu-list")
    clickText(getString(Res.string.download_to_device))
    await("download") { DownloadedTrackRegistry.visibleTo(source).size == 1 }
    val download = DownloadedTrackRegistry.visibleTo(source).single()
    check(download.ownerUserId == owner && download.songName == names.first())
    val saved = SystemFileSystem.source(Path(download.location)).buffered().use { it.readByteArray() }
    check(saved.contentEquals(cloudAudioFixture(download.songName)))
    record("download-verified")
    clickDescription(getString(Res.string.close))
    waitGone("song-menu-list")

    openAccount()
    logout()
    val other = login("b@example.test")
    check(other != owner)
    showLibrary()
    waitText(empty)
    check(songs.isEmpty() && PlayerManager.currentSong.value == null && PlayerManager.currentQueue.value.isEmpty())
    check(DownloadedTrackRegistry.visibleTo(starMusicCloudSourceId(other, ORIGIN)).isEmpty())
    check(StarMusicCloudApi.tracks().tracks.isEmpty())
    record("isolated-b")
    openAccount()
    logout()
    check(login("a@example.test") == owner)
    showLibrary()
    for (name in names) waitText(name)
    check(songs.size == 2 && songs.map { it.data }.toSet() == ids)
    check(DownloadedTrackRegistry.visibleTo(source).single() == download)
    record("restored-a")

    clickText(names.first())
    waitPlaying(names.first())
    record("background")
    withTimeout(300_000L) {
        while (!SystemFileSystem.exists(Path("$FILES/foreground.ack"))) delay(250)
    }
    waitPlaying(names.first())
    clickDescription(getString(Res.string.pause))
    await("paused after returning") { PlayerManager.pause.value }
    record("foreground-verified")

    // Cleanup and verify the remote library independently of the displayed list.
    for (song in songs.toList()) {
        check(MediaLibraryController.deleteFromSource(song) is ProviderResult.Success)
    }
    MediaLibraryController.syncStarMusicCloud()
    waitText(empty)
    check(songs.isEmpty() && StarMusicCloudApi.tracks().tracks.isEmpty())
    openAccount()
    logout()
    record("deleted-and-logged-out")
}
