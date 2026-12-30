package com.zxhhyj.music.app.startup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CloudLibrarySyncObserverTest {

    private val dispatcher = StandardTestDispatcher()
    private val identities = MutableStateFlow(CloudLibrarySyncIdentity(null, null, 0L))

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun TestScope.settle() {
        advanceUntilIdle()
    }

    private fun TestScope.observerScope() = CoroutineScope(StandardTestDispatcher(testScheduler))

    private fun login(name: String, server: String, gen: Long) {
        identities.value = CloudLibrarySyncIdentity(name, server, gen)
    }

    private fun logout(gen: Long) {
        identities.value = CloudLibrarySyncIdentity(null, null, gen)
    }

    @Test
    fun `guest start then login A sync, logout, login B sync`() = runTest {
        val syncs = mutableListOf<String>()
        val firstSync = startCloudLibrarySyncObserver(
            scope = observerScope(),
            identities = identities,
            isLoggedIn = { identities.value.subject != null },
            sync = { syncs += identities.value.subject.orEmpty() },
        )
        settle()

        // 游客启动：观察者仍然建立，初始同步不阻塞。
        assertTrue(firstSync.isCompleted)
        assertEquals(emptyList(), syncs)

        login("user-a", "https://music.example.com", 1L)
        settle()
        assertEquals(listOf("user-a"), syncs)

        logout(2L)
        settle()
        assertEquals(listOf("user-a", ""), syncs, "退出账号必须触发同步以清理失效云来源、索引和队列")

        login("user-b", "https://music.example.com", 3L)
        settle()
        assertEquals(listOf("user-a", "", "user-b"), syncs, "游客之后登录 B 也必须触发同步")
    }

    @Test
    fun `logged-in start awaits initial sync`() = runTest {
        login("user-a", "https://music.example.com", 1L)
        val syncs = mutableListOf<String>()
        val firstSync = startCloudLibrarySyncObserver(
            scope = observerScope(),
            identities = identities,
            isLoggedIn = { identities.value.subject != null },
            sync = { syncs += identities.value.subject.orEmpty() },
        )
        settle()
        assertTrue(firstSync.isCompleted)
        assertEquals(listOf("user-a"), syncs)
    }

    @Test
    fun `same account with new session generation resyncs`() = runTest {
        login("user-a", "https://music.example.com", 1L)
        val syncs = mutableListOf<String>()
        startCloudLibrarySyncObserver(
            scope = observerScope(),
            identities = identities,
            isLoggedIn = { identities.value.subject != null },
            sync = { syncs += "sync" },
        )
        settle()
        identities.value = CloudLibrarySyncIdentity("user-a", "https://music.example.com", 2L)
        settle()
        assertEquals(listOf("sync", "sync"), syncs)
    }

    @Test
    fun replacedSessionWaitsForItsOwnInitialSync() = runTest {
        login("user-a", "https://music.example.com", 1L)
        val first = CompletableDeferred<Unit>()
        val replacement = CompletableDeferred<Unit>()
        val initial = startCloudLibrarySyncObserver(
            scope = observerScope(),
            identities = identities,
            isLoggedIn = { true },
            sync = { if (identities.value.generation == 1L) first.await() else replacement.await() },
        )
        settle()
        assertFalse(initial.isCompleted)
        login("user-b", "https://music.example.com", 2L)
        settle()
        assertFalse(initial.isCompleted)
        replacement.complete(Unit)
        settle()
        assertTrue(initial.isCompleted)
    }

    @Test
    fun logoutBeforeFirstIdentityReleasesStartup() = runTest {
        val initial = startCloudLibrarySyncObserver(
            scope = observerScope(),
            identities = identities,
            isLoggedIn = { true },
            sync = { error("No identity to sync") },
        )
        settle()
        assertTrue(initial.isCompleted)
    }

    @Test
    fun firstSyncTimeoutDoesNotLeaveTheHomeScreenLoading() = runTest {
        login("user-a", "https://music.example.com", 1L)
        val initial = startCloudLibrarySyncObserver(
            scope = observerScope(),
            identities = identities,
            isLoggedIn = { true },
            sync = { withTimeout(250) { awaitCancellation() } },
        )
        settle()
        assertTrue(initial.isCompleted)
    }
}
