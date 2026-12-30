package com.zxhhyj.music.data.auth

import com.zxhhyj.sae.data.media.http.MediaHttpResponse
import kotlin.test.*
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

class CloudRequestPolicyTest {
    @Test
    fun cooldownUsesRetryAfterAndKeepsAccountsSeparate() = runTest {
        var time = 0L
        val policy = CloudRequestPolicy { time }
        var calls = 0
        suspend fun get(token: String) = policy.send("GET", "/api/v1/tracks", token) {
            calls++
            if (calls == 1) MediaHttpResponse(429, "", mapOf("retry-after" to listOf("20")))
            else MediaHttpResponse(200, token)
        }
        assertEquals(429, get("a").status)
        time = 19_999
        assertEquals(429, get("a").status)
        assertEquals("b", get("b").body)
        assertEquals("b", get("b").body)
        assertEquals(2, calls)
        time = 21_000
        assertEquals("a", get("a").body)
        policy.send("DELETE", "/api/v1/tracks/id", "a") { MediaHttpResponse(204, "") }
        assertEquals("a", get("a").body)
        assertEquals(4, calls)
    }

    @Test
    fun uploadCompletionInvalidatesInFlightReads() = runTest {
        val policy = CloudRequestPolicy { 1L }
        val path = "/api/v1/tracks"
        policy.send("GET", path, "a") {
            policy.invalidateReads()
            MediaHttpResponse(200, "old")
        }
        assertEquals("new", policy.send("GET", path, "a") { MediaHttpResponse(200, "new") }.body)
        policy.invalidateReads()
        assertEquals("latest", policy.send("GET", path, "a") { MediaHttpResponse(200, "latest") }.body)
    }

    @Test
    fun retriesTransientReadFailuresOnly() = runTest {
        val policy = CloudRequestPolicy()
        var calls = 0
        suspend fun fail(method: String) = policy.send(method, "url", null) { calls++; throw IOException("offline") }
        assertFailsWith<IOException> { fail("POST") }
        assertEquals(1, calls)
        assertFailsWith<IOException> { fail("GET") }
        assertEquals(4, calls)
        repeat(2) {
            assertEquals(503, policy.send("POST", "url", null) { calls++; MediaHttpResponse(503, "") }.status)
        }
        assertEquals(5, calls)
    }
}
