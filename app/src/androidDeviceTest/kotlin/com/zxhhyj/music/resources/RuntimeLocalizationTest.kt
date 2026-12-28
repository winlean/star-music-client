package com.zxhhyj.music.resources

import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

class RuntimeLocalizationTest {
    @Test
    fun runtimeResolvesBothLanguagesAndEnglishCounts() = runBlocking {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("en-US"))
            assertEquals("0 songs", getPluralString(Res.plurals.song_count, 0, 0))
            assertEquals("1 song", getPluralString(Res.plurals.song_count, 1, 1))
            assertEquals("2 songs", getPluralString(Res.plurals.song_count, 2, 2))
            assertEquals("Refresh My NAS", getString(Res.string.source_refresh_description, "My NAS"))
            Locale.setDefault(Locale.forLanguageTag("zh-CN"))
            assertEquals("1 首歌曲", getPluralString(Res.plurals.song_count, 1, 1))
            assertEquals("2 首歌曲", getPluralString(Res.plurals.song_count, 2, 2))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
