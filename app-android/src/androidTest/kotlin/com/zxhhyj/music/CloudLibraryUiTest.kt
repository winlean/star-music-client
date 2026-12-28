package com.zxhhyj.music

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.data.media.starMusicCloudSourceId
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.account
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.delete_from_server
import com.zxhhyj.music.resources.download_to_device
import com.zxhhyj.music.resources.library_empty_title
import com.zxhhyj.music.resources.next_track
import com.zxhhyj.music.resources.pause
import com.zxhhyj.sae.domain.model.media.ProviderResult
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.junit.Assume.assumeTrue
import org.junit.Rule

/** 只在一次性 Android 15 模拟器和 adb reverse 连接的测试库上执行。 */
class CloudLibraryUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val songs get() = MediaLibraryController.currentCatalog.songs
    private lateinit var activity: MainActivity

    @Test
    fun uploadPlayDownloadAndSwitchAccounts() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("cloudUi") == "true")
        runBlocking { withTimeout(30_000) { AppInitializer.awaitPlaybackReady() } }
        check(AuthController.user == null && songs.isEmpty()) { "Use an empty emulator" }
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val server = SettingsController.MusicServerUrl
        val consent = SettingsController.AgreePrivacyPolicy
        try {
            instrumentation.runOnMainSync {
                SettingsController.MusicServerUrl = ORIGIN
                SettingsController.AgreePrivacyPolicy = true
            }
            activity = instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            ) as MainActivity
            openAccount()
            val owner = login("a@example.test")
            val webSync = InstrumentationRegistry.getArguments().getString("webSync") == "true"
            if (webSync) {
                verifyAndDeleteWebUpload(owner)
            }
            upload("CloudAlpha")
            upload("CloudBeta")
            showLibrary()
            val names = songs.map { it.songName }
            assertEquals(setOf("CloudAlpha", "CloudBeta"), names.toSet())
            assertEquals(2, names.size)
            assertTrue(songs.all { it.sourceId == starMusicCloudSourceId(owner, ORIGIN) })

            click(hasText(names.first()) and hasClickAction())
            waitForPlayback(names.first())
            click(hasContentDescription(label(Res.string.next_track)))
            waitForPlayback(names.last())
            click(hasContentDescription(label(Res.string.pause)))
            await("paused") { PlayerManager.pause.value }

            click(hasTestTag("song-menu"))
            click(hasText(label(Res.string.download_to_device)) and hasClickAction())
            val source = starMusicCloudSourceId(owner, ORIGIN)
            await("download saved") { DownloadedTrackRegistry.visibleTo(source).size == 1 }
            val download = DownloadedTrackRegistry.visibleTo(source).single()
            assertEquals(owner, download.ownerUserId)
            assertContentEquals(asset(download.songName), File(download.location).readBytes())
            back()
            if (webSync) verifyOfflinePlayback(download.songName, download.location)

            openAccount()
            logout()
            val other = login("b@example.test")
            assertNotEquals(owner, other)
            showLibrary()
            waitNode(hasText(label(Res.string.library_empty_title)))
            assertTrue(songs.isEmpty())
            assertTrue(PlayerManager.playlist.value.isNullOrEmpty())
            assertTrue(PlayerManager.currentSong.value == null)
            assertTrue(DownloadedTrackRegistry.visibleTo(starMusicCloudSourceId(other, ORIGIN)).isEmpty())

            openAccount()
            logout()
            assertEquals(owner, login("a@example.test"))
            showLibrary()
            await("owner library restored") { songs.size == 2 }
            names.forEach { waitNode(hasText(it)) }
            assertEquals(download, DownloadedTrackRegistry.visibleTo(source).single())
            openAccount()
            logout()
        } finally {
            instrumentation.runOnMainSync {
                if (::activity.isInitialized) activity.finish()
                SettingsController.MusicServerUrl = server
                SettingsController.AgreePrivacyPolicy = consent
            }
        }
    }

    // Only the Playwright loopback proxy handles these two control requests.
    private fun linkRequest(path: String, method: String = "POST"): Int {
        val request = URL(ORIGIN + path).openConnection() as HttpURLConnection
        return try {
            request.requestMethod = method
            request.connectTimeout = 3_000
            request.readTimeout = 3_000
            request.useCaches = false
            request.instanceFollowRedirects = false
            request.responseCode
        } finally {
            request.disconnect()
        }
    }

    private fun verifyOfflinePlayback(title: String, location: String) {
        compose.runOnIdle { PlayerManager.clearPlayList() }
        await("clear online player") { PlayerManager.currentSong.value == null }
        try {
            assertEquals(204, linkRequest("/offline"))
            assertFailsWith<IOException> { linkRequest("/api/health", "GET") }
            click(hasText(title) and hasClickAction())
            waitForPlayback(title)
            val ref = PlayerManager.currentQueue.value.single { it.name == title }.ref
            val resolved = runBlocking { withTimeout(5_000) { MediaLibraryController.resolvePlayback(ref) } }
            assertTrue(resolved is ProviderResult.Success)
            assertEquals(location, resolved.value.uri)
            Log.i("CloudUi", "offline playback from the downloaded file verified")
            click(hasContentDescription(label(Res.string.pause)))
            await("paused offline playback") { PlayerManager.pause.value }
        } finally {
            assertEquals(204, linkRequest("/online"))
        }
        assertEquals(200, linkRequest("/api/health", "GET"))
    }

    private fun verifyAndDeleteWebUpload(owner: String) {
        showLibrary()
        waitNode(hasText("CloudWeb"))
        val webTrack = songs.single()
        assertEquals("CloudWeb", webTrack.songName)
        assertEquals(starMusicCloudSourceId(owner, ORIGIN), webTrack.sourceId)
        click(hasTestTag("song-menu"))
        val menu = hasTestTag("song-menu-list")
        waitNode(menu)
        val delete = hasText(label(Res.string.delete)) and hasClickAction()
        compose.onNode(menu).performScrollToNode(delete)
        click(delete)
        click(hasText(label(Res.string.delete_from_server)) and hasClickAction())
        waitNode(hasText(label(Res.string.library_empty_title)))
        assertTrue(songs.isEmpty())
        openAccount()
    }

    private fun label(resource: StringResource) = runBlocking { getString(resource) }

    private fun await(step: String, ready: () -> Boolean) {
        Log.i("CloudUi", step)
        compose.waitUntil(conditionDescription = step, timeoutMillis = 30_000, condition = ready)
    }

    private fun waitNode(matcher: SemanticsMatcher) {
        await(matcher.description) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(matcher: SemanticsMatcher) {
        val enabled = matcher and isEnabled()
        waitNode(enabled)
        compose.onAllNodes(enabled)[0].performClick()
    }

    private fun back() {
        compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun openAccount() {
        click(hasTestTag("nav-settings"))
        click(hasText(label(Res.string.account)) and hasClickAction())
        waitNode(hasTestTag("account-list"))
    }

    private fun showLibrary() {
        back()
        click(hasTestTag("nav-library"))
    }

    private fun login(email: String): String {
        await("login fields") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 2 }
        check(SettingsController.MusicServerUrl == ORIGIN)
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement(email)
        fields[1].performTextReplacement("MusicUiTest!2026")
        click(hasTestTag("account-login"))
        waitNode(hasTestTag("account-logout"))
        assertEquals(email, AuthController.user?.email)
        return assertNotNull(AuthController.user?.sub)
    }

    private fun logout() {
        click(hasTestTag("account-logout"))
        waitNode(hasTestTag("account-login"))
    }

    private fun asset(title: String) = instrumentation.context.assets.open("$title.flac").use { it.readBytes() }

    // 只替换系统文件选择器的返回值，应用仍经 ActivityResult、ContentResolver 和真实 HTTP 上传。
    private fun upload(title: String) {
        val resolver = context.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$title.flac")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/flac")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(asset(title)) }
            val monitor = instrumentation.addMonitor(
                IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("*/*")
                },
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)), true,
            )
            try {
                compose.onNode(hasTestTag("account-list")).performScrollToNode(hasTestTag("cloud-upload"))
                waitNode(hasTestTag("cloud-upload") and isEnabled())
                compose.onNode(hasTestTag("cloud-upload")).performScrollTo().performClick()
                await("uploaded $title") { songs.any { it.songName == title } }
                assertEquals(1, monitor.hits)
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun waitForPlayback(title: String) {
        await("playing $title") {
            PlayerManager.currentSong.value?.songName == title &&
                !PlayerManager.pause.value && PlayerManager.progress.value >= 200
        }
    }

    private companion object {
        const val ORIGIN = "http://127.0.0.1:18081"
    }
}
