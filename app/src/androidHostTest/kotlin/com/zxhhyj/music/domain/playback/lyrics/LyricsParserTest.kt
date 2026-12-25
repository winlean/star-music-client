package com.zxhhyj.music.domain.playback.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 锁定标准、逐词及非定时歌词的解析行为。 / Covers parsing of standard, word-timed, and untimed lyrics. */
class LyricsParserTest {
    @Test
    fun standardAndLegacyTimestampsUseMillisecondsAndSortLines() {
        val raw = """
            [01:00]Minute
            [00:02.345]Millisecond fraction
            [00:02.7]Tenth fraction
            [00:02.03]Hundredth fraction
            [00:02:12]Legacy centiseconds
            [00:01]Whole second
        """.trimIndent()

        assertTimedLines(
            raw,
            TimedLyricLine(1_000, "Whole second"),
            TimedLyricLine(2_030, "Hundredth fraction"),
            TimedLyricLine(2_120, "Legacy centiseconds"),
            TimedLyricLine(2_345, "Millisecond fraction"),
            TimedLyricLine(2_700, "Tenth fraction"),
            TimedLyricLine(60_000, "Minute"),
        )
    }

    @Test
    fun consecutiveLeadingTimestampsRepeatTheWholeLine() {
        assertTimedLines(
            "  [00:07.50] \t[00:02][00:05.1]   Repeat   this  ",
            TimedLyricLine(2_000, "Repeat   this"),
            TimedLyricLine(5_100, "Repeat   this"),
            TimedLyricLine(7_500, "Repeat   this"),
        )
    }

    @Test
    fun inlineSquareTimestampsKeepTextBeforeFirstInlineTagAndSetTerminalEnd() {
        assertTimedLines(
            "[00:20.100]Sun[00:20.300]lit[00:21.000]",
            TimedLyricLine(
                startMs = 20_100,
                text = "Sunlit",
                segments = listOf(LyricSegment(20_100, "Sun"), LyricSegment(20_300, "lit")),
                endMs = 21_000,
            ),
        )
    }

    @Test
    fun inlineSquareTimestampsPreserveSpacesAcrossFragments() {
        assertTimedLines(
            "\t[00:10.125]Copper  [00:10.500] lantern[00:11.00] glows  ",
            TimedLyricLine(
                startMs = 10_125,
                text = "Copper   lantern glows",
                segments = listOf(
                    LyricSegment(10_125, "Copper  "),
                    LyricSegment(10_500, " lantern"),
                    LyricSegment(11_000, " glows"),
                ),
            ),
        )
    }

    @Test
    fun leadingAngleTimestampStartsFirstSegmentWithoutReplacingLineStart() {
        assertTimedLines(
            "[00:30.100]<00:30.250>Paper <00:31.020>boats &quot;drift&quot;<00:31.500>",
            TimedLyricLine(
                startMs = 30_100,
                text = "Paper boats \"drift\"",
                segments = listOf(LyricSegment(30_250, "Paper "), LyricSegment(31_020, "boats \"drift\"")),
                endMs = 31_500,
            ),
        )
    }

    @Test
    fun consecutiveLeadingTimestampsShiftAngleSegmentsAndEndForEachRepeat() {
        assertTimedLines(
            "[00:01][00:10]<00:10.100>One <00:10.350>two<00:10.900>",
            TimedLyricLine(
                startMs = 1_000,
                text = "One two",
                segments = listOf(LyricSegment(1_100, "One "), LyricSegment(1_350, "two")),
                endMs = 1_900,
            ),
            TimedLyricLine(
                startMs = 10_000,
                text = "One two",
                segments = listOf(LyricSegment(10_100, "One "), LyricSegment(10_350, "two")),
                endMs = 10_900,
            ),
        )
    }

    @Test
    fun identicalRowsDoNotBecomeTranslationsAndFirstDistinctTranslationWins() {
        val raw = """
            [00:02.0]Main
            [00:02.00]Main
            [00:02.000]First translation
            [00:02:00]First translation
            [00:02]Later translation
            [00:01]Only text
            [00:01]Only text
        """.trimIndent()

        assertTimedLines(
            raw,
            TimedLyricLine(1_000, "Only text"),
            TimedLyricLine(2_000, "Main", translation = "First translation"),
        )
    }

    @Test
    fun lastValidPositiveOffsetDelaysLinesSegmentsAndEnd() {
        val raw = """
            [offset:-900]
            [00:01.100]Frost[00:01.200] line[00:01.950]
            [offset:+240]
            [00:03]Next
            [offset:oops]
            [offset:+999999999999999999999999999]
        """.trimIndent()

        assertTimedLines(
            raw,
            TimedLyricLine(
                startMs = 1_340,
                text = "Frost line",
                segments = listOf(LyricSegment(1_340, "Frost"), LyricSegment(1_440, " line")),
                endMs = 2_190,
            ),
            TimedLyricLine(3_240, "Next"),
        )
    }

    @Test
    fun negativeOffsetClampsTimesWithoutMergingDistinctOriginalStarts() {
        val raw = """
            [00:00.800]Later[00:01.100] ripple[00:01.600]
            [00:00.500]Earlier[00:00.600] pebble[00:00.950]
            [00:00.500]First translation
            [offset:-1000]
        """.trimIndent()

        assertTimedLines(
            raw,
            TimedLyricLine(
                startMs = 0,
                text = "Earlier pebble",
                translation = "First translation",
                segments = listOf(LyricSegment(0, "Earlier"), LyricSegment(0, " pebble")),
                endMs = 0,
            ),
            TimedLyricLine(
                startMs = 0,
                text = "Later ripple",
                segments = listOf(LyricSegment(0, "Later"), LyricSegment(100, " ripple")),
                endMs = 600,
            ),
        )
    }

    @Test
    fun activeLineIndexSelectsTheMostRecentStartOrTheFirstLine() {
        val document = assertIs<LyricsDocument.Timed>(
            LyricsParser.parse("[00:01]First\n[00:02]Middle\n[00:03]Last"),
        )

        assertEquals(0, document.activeLineIndex(500))
        assertEquals(1, document.activeLineIndex(2_000))
        assertEquals(1, document.activeLineIndex(2_500))
        assertEquals(2, document.activeLineIndex(4_000))
    }

    @Test
    fun activeLineIndexSelectsTheLastOfTheStartsClampedToZero() {
        val document = assertIs<LyricsDocument.Timed>(
            LyricsParser.parse("[offset:-3000]\n[00:01]First\n[00:02]Second\n[00:03]Third"),
        )

        assertEquals(listOf(0L, 0L, 0L), document.lines.map { it.startMs })
        assertEquals(2, document.activeLineIndex(0))
    }

    @Test
    fun missingBlankAndMetadataOnlyInputAreEmpty() {
        val metadata = """
            [ti:Title]
            [ar:Artist]
            [al:Album]
            [by:Author]
            [au:Composer]
            [la:en]
            [re:Editor]
            [ve:1.0]
            [length:02:30]
            [offset:+120]
        """.trimIndent()

        for (raw in listOf(null, "", " \t\r\n ", metadata)) {
            assertEquals(LyricsDocument.Empty, LyricsParser.parse(raw), "Input: $raw")
        }
    }

    @Test
    fun plainLyricsPreserveLiteralBracketsAndDecodeQuotedText() {
        val raw = "[ti:Fixture]\r\n  [stage:quiet]  Keep &quot;raw&quot;\r\n\tNext <aside>  "

        assertEquals(
            LyricsDocument.Plain(listOf("[stage:quiet]  Keep \"raw\"", "Next <aside>")),
            LyricsParser.parse(raw),
        )
    }

    @Test
    fun validTimedRowsWinOverUntimedAndMalformedRowsWithoutLosingLiteralText() {
        val raw = """
            Heading without a timestamp
            [00:01.0000]Too many decimal places
            [999999999999999999999999:00.00]Overflowing timestamp
            [00:02]Keep [00:bad] <aside> &quot;as written&quot;
            Untimed footer with [notes]
        """.trimIndent()

        assertTimedLines(raw, TimedLyricLine(2_000, "Keep [00:bad] <aside> \"as written\""))
    }

    @Test
    fun resolveSegmentTimingsChainsNextSegmentUsesLineEndAndCapsLongInterlude() {
        val explicitLineEnd = TimedLyricLine(
            startMs = 1_000,
            text = "Sunlit sky",
            segments = listOf(
                LyricSegment(1_000, "Sun"),
                LyricSegment(1_300, "lit "),
                LyricSegment(1_700, "sky"),
            ),
            endMs = 2_400,
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 3, 1_000, 1_300),
                ResolvedLyricSegment(3, 7, 1_300, 1_700),
                ResolvedLyricSegment(7, 10, 1_700, 2_400),
            ),
            explicitLineEnd.resolveSegmentTimings(nextLineStartMs = 9_000),
        )

        val interludeLine = TimedLyricLine(
            startMs = 5_000,
            text = "One two",
            segments = listOf(LyricSegment(5_000, "One "), LyricSegment(5_500, "two")),
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 4, 5_000, 5_500),
                ResolvedLyricSegment(4, 7, 5_500, 6_200),
            ),
            interludeLine.resolveSegmentTimings(nextLineStartMs = 6_200),
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 4, 5_000, 5_500),
                ResolvedLyricSegment(4, 7, 5_500, 8_500),
            ),
            interludeLine.resolveSegmentTimings(nextLineStartMs = 20_000),
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 4, 5_000, 5_500),
                ResolvedLyricSegment(4, 7, 5_500, 6_700),
            ),
            interludeLine.resolveSegmentTimings(nextLineStartMs = null),
        )
    }

    @Test
    fun resolveSegmentTimingsHonorsExplicitSegmentEndAndRejectsMisalignedSegments() {
        val explicitSegmentEnd = TimedLyricLine(
            startMs = 2_000,
            text = "AB",
            segments = listOf(
                LyricSegment(2_000, "A", endMs = 2_250),
                LyricSegment(2_500, "B", endMs = 2_900),
            ),
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 1, 2_000, 2_250),
                ResolvedLyricSegment(1, 2, 2_500, 2_900),
            ),
            explicitSegmentEnd.resolveSegmentTimings(nextLineStartMs = 4_000),
        )

        val misaligned = TimedLyricLine(
            startMs = 1_000,
            text = "Hello world",
            segments = listOf(LyricSegment(1_000, "Hello"), LyricSegment(1_400, "nope")),
        )
        assertEquals(emptyList(), misaligned.resolveSegmentTimings())

        val zeroDuration = TimedLyricLine(
            startMs = 0,
            text = "Go!",
            segments = listOf(LyricSegment(0, "Go", endMs = 0), LyricSegment(0, "!")),
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 2, 0, 0),
                ResolvedLyricSegment(2, 3, 0, 1_200),
            ),
            zeroDuration.resolveSegmentTimings(),
        )
    }

    private fun assertTimedLines(raw: String, vararg expected: TimedLyricLine) {
        val document = assertIs<LyricsDocument.Timed>(LyricsParser.parse(raw))
        assertEquals(expected.toList(), document.lines)
    }
}
