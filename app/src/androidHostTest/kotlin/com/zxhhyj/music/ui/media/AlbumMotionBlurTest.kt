package com.zxhhyj.music.ui.media

import kotlin.test.Test
import kotlin.test.assertEquals

class AlbumMotionBlurTest {

    @Test
    fun resolveBackdropModePrefersProcessedBitmap() {
        assertEquals(
            BackdropMode.Bitmap,
            resolveBackdropMode(albumUrl = null, hasBitmap = true, loadFailed = true),
        )
        assertEquals(
            BackdropMode.Bitmap,
            resolveBackdropMode(albumUrl = "/music/cover.jpg", hasBitmap = true, loadFailed = false),
        )
    }

    @Test
    fun resolveBackdropModeFallsBackWhenMissingBlankLocalOrFailed() {
        assertEquals(
            BackdropMode.Fallback,
            resolveBackdropMode(albumUrl = null, hasBitmap = false, loadFailed = false),
        )
        assertEquals(
            BackdropMode.Fallback,
            resolveBackdropMode(albumUrl = "   ", hasBitmap = false, loadFailed = false),
        )
        assertEquals(
            BackdropMode.Fallback,
            resolveBackdropMode(albumUrl = "/storage/song.mp3", hasBitmap = false, loadFailed = false),
        )
        assertEquals(
            BackdropMode.Fallback,
            resolveBackdropMode(albumUrl = "https://example.com/cover.jpg", hasBitmap = false, loadFailed = true),
        )
    }

    @Test
    fun resolveBackdropModeKeepsRemoteBlurWhileLoadingOrUnsupported() {
        assertEquals(
            BackdropMode.RemoteBlur,
            resolveBackdropMode(albumUrl = "https://example.com/cover.jpg", hasBitmap = false, loadFailed = false),
        )
        assertEquals(
            BackdropMode.RemoteBlur,
            resolveBackdropMode(albumUrl = "content://media/external/images/1", hasBitmap = false, loadFailed = false),
        )
        assertEquals(
            BackdropMode.RemoteBlur,
            resolveBackdropMode(albumUrl = "data:image/png;base64,AAAA", hasBitmap = false, loadFailed = false),
        )
    }

    @Test
    fun resolveDisplayedBackdropHoldsPreviousWhileLoadingNextBitmap() {
        val previous = BackdropTransitionState(cacheKey = "songA", mode = BackdropMode.Bitmap, url = "/a.jpg")
        val held = resolveDisplayedBackdrop(
            previous = previous,
            normalizedUrl = "/b.jpg",
            cacheKey = "songB",
            hasBitmap = false,
            loadFailed = false,
            bitmapUnsupported = false,
        )
        assertEquals(previous, held)
    }

    @Test
    fun resolveDisplayedBackdropTransitionsToNextBitmapFallbackOrRemoteBlur() {
        val previous = BackdropTransitionState(cacheKey = "songA", mode = BackdropMode.Bitmap, url = "/a.jpg")
        val nextBitmap = resolveDisplayedBackdrop(
            previous = previous,
            normalizedUrl = "/b.jpg",
            cacheKey = "songB",
            hasBitmap = true,
            loadFailed = false,
            bitmapUnsupported = false,
        )
        assertEquals(BackdropTransitionState("songB", BackdropMode.Bitmap, "/b.jpg"), nextBitmap)

        val noCover = resolveDisplayedBackdrop(
            previous = previous,
            normalizedUrl = null,
            cacheKey = null,
            hasBitmap = false,
            loadFailed = false,
            bitmapUnsupported = false,
        )
        assertEquals(BackdropTransitionState(null, BackdropMode.Fallback, null), noCover)

        val failed = resolveDisplayedBackdrop(
            previous = previous,
            normalizedUrl = "/broken.jpg",
            cacheKey = "broken",
            hasBitmap = false,
            loadFailed = true,
            bitmapUnsupported = false,
        )
        assertEquals(BackdropTransitionState(null, BackdropMode.Fallback, null), failed)

        val unsupportedRemote = resolveDisplayedBackdrop(
            previous = previous,
            normalizedUrl = "https://example.com/c.jpg",
            cacheKey = "songC",
            hasBitmap = false,
            loadFailed = false,
            bitmapUnsupported = true,
        )
        assertEquals(
            BackdropTransitionState("songC", BackdropMode.RemoteBlur, "https://example.com/c.jpg"),
            unsupportedRemote,
        )
    }
}
