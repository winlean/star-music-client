package com.zxhhyj.music.resources

import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 防止翻译缺键、格式参数不匹配和数量分支遗漏。 / Guards against missing translations, mismatched arguments, and missing plural forms. */
@kotlin.test.Ignore("Needs an Android runtime: Compose resources resolve through android.content.res.Resources.getSystem().")
class LocalizationResourcesTest {
    private val resourcesRoot: File
        get() = listOf(
            File("src/commonMain/composeResources"),
            File("app/src/commonMain/composeResources"),
        ).firstOrNull { it.isDirectory } ?: error("Cannot locate Compose resource sources")

    @Test
    fun englishCoversEveryDefaultResourceWithMatchingArguments() {
        val defaults = readResources("values")
        val english = readResources("values-en")
        assertEquals(defaults.keys, english.keys, "Default and English resource keys differ")
        defaults.forEach { (key, forms) ->
            val translated = assertNotNull(english[key])
            val expectedArguments = arguments(forms.values.first())
            forms.forEach { (_, text) -> assertEquals(expectedArguments, arguments(text), key) }
            translated.forEach { (_, text) ->
                assertTrue(text.isNotBlank(), "Empty translation: $key")
                assertEquals(expectedArguments, arguments(text), "Arguments differ: $key")
                assertFalse(Regex("[\\p{IsHan}]").containsMatchIn(text), "Chinese text in English resource: $key")
            }
        }
    }

    @Test
    fun englishCountsHaveSingularAndPluralForms() {
        val english = readResources("values-en")
        val expected = setOf(
            "song_count", "song_count_short",
            "search_album_count", "search_artist_count", "library_song_summary",
        )
        expected.forEach { name ->
            val forms = assertNotNull(english["plurals:$name"])
            assertTrue("one" in forms && "other" in forms, "Missing one/other form: $name")
            assertTrue(forms.getValue("one") != forms.getValue("other"), "Identical English forms: $name")
        }
        readResources("values").filterKeys { it.startsWith("plurals:") }.forEach { (key, forms) ->
            assertTrue("other" in forms, "Missing default plural form: $key")
        }
    }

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

    private fun readResources(directory: String): Map<String, Map<String, String>> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val document = factory.newDocumentBuilder().parse(File(resourcesRoot, "$directory/strings.xml"))
        val children = document.documentElement.childNodes
        val result = linkedMapOf<String, Map<String, String>>()
        for (index in 0 until children.length) {
            val element = children.item(index) as? Element ?: continue
            val key = "${element.tagName}:${element.getAttribute("name")}"
            val forms = if (element.tagName == "plurals") {
                val items = element.getElementsByTagName("item")
                buildMap {
                    for (itemIndex in 0 until items.length) {
                        val item = items.item(itemIndex) as Element
                        val quantity = item.getAttribute("quantity")
                        assertFalse(quantity in this, "Duplicate plural form: $key/$quantity")
                        put(quantity, item.textContent)
                    }
                }
            } else {
                mapOf("value" to element.textContent)
            }
            assertFalse(key in result, "Duplicate resource: $key")
            result[key] = forms
        }
        return result
    }

    private fun arguments(text: String): List<String> =
        Regex("%[0-9]+\\$[ds]").findAll(text).map { it.value }.sorted().toList()
}
