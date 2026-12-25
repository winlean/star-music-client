package com.zxhhyj.music.domain.playback.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 锁定 TTML 逐字/行级歌词、翻译、命名空间、时间表达式与异常兜底行为。 */
class TtmlLyricsParserTest {
    @Test
    fun parsesAppleMusicStyleWordTimedTtmlWithSpacesAndGaps() {
        val raw = """
            <?xml version="1.0" encoding="utf-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <body>
                <div>
                  <p begin="00:00:00.000" end="00:00:01.736" itunes:key="L1"><span begin="00:00:00.000" end="00:00:00.108">阿</span><span begin="00:00:00.109" end="00:00:00.217">楚</span><span begin="00:00:00.217" end="00:00:00.325"> (</span><span begin="00:00:00.326" end="00:00:00.651">Live) - </span><span begin="00:00:00.651" end="00:00:01.085">TIA </span><span begin="00:00:01.086" end="00:00:01.737">RAY</span></p>
                  <p begin="00:03:39.304" end="00:03:50.572" itunes:key="L55"><span begin="00:03:39.304" end="00:03:39.779">为</span><span begin="00:03:39.779" end="00:03:41.004">我</span><span begin="00:03:43.555" end="00:03:44.493">守</span><span begin="00:03:44.493" end="00:03:50.572">望</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val document = assertIs<LyricsDocument.Timed>(LyricsParser.parse(raw))
        assertEquals(
            listOf(
                TimedLyricLine(
                    startMs = 0L,
                    text = "阿楚 (Live) - TIA RAY",
                    segments = listOf(
                        LyricSegment(0L, "阿", 108L),
                        LyricSegment(109L, "楚 ", 217L),
                        LyricSegment(217L, "(", 325L),
                        LyricSegment(326L, "Live) - ", 651L),
                        LyricSegment(651L, "TIA ", 1_085L),
                        LyricSegment(1_086L, "RAY", 1_737L),
                    ),
                    endMs = 1_736L,
                ),
                TimedLyricLine(
                    startMs = 219_304L,
                    text = "为我守望",
                    segments = listOf(
                        LyricSegment(219_304L, "为", 219_779L),
                        LyricSegment(219_779L, "我", 221_004L),
                        LyricSegment(223_555L, "守", 224_493L),
                        LyricSegment(224_493L, "望", 230_572L),
                    ),
                    endMs = 230_572L,
                ),
            ),
            document.lines,
        )
        assertEquals(
            listOf(
                ResolvedLyricSegment(0, 1, 219_304L, 219_779L),
                ResolvedLyricSegment(1, 2, 219_779L, 221_004L),
                ResolvedLyricSegment(2, 3, 223_555L, 224_493L),
                ResolvedLyricSegment(3, 4, 224_493L, 230_572L),
            ),
            document.lines[1].resolveSegmentTimings(),
        )
    }

    @Test
    fun parsesLineLevelTtmlWithHeadAndInlineTranslationsAndSkipsBgAndRoman() {
        val raw = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <head>
                <metadata>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L1">第一句译文</text>
                        <text for="L2">不会覆盖内联译文</text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="zh-Latn">
                        <text for="L1">di yi ju</text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div>
                  <p begin="00:05.50" end="00:08.00" itunes:key="L1">First line <span ttm:role="x-bg">(echo)</span><span ttm:role="x-roman">roman</span></p>
                  <p begin="00:05.50" dur="2.5s" itunes:key="L2">Second simultaneous line<span ttm:role="x-translation" xml:lang="zh-Hans">内联译文</span><span ttm:role="x-translation" xml:lang="ja">日本語訳</span></p>
                  <p begin="10s" dur="500ms" ttm:role="x-bg">Skipped backing paragraph</p>
                  <p begin="12.5s">Offset seconds &amp; &#x1F3B5; &quot;quoted&quot;</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val document = assertIs<LyricsDocument.Timed>(LyricsParser.parse(raw))
        assertEquals(
            listOf(
                TimedLyricLine(
                    startMs = 5_500L,
                    text = "First line",
                    translation = "第一句译文",
                    endMs = 8_000L,
                ),
                TimedLyricLine(
                    startMs = 5_500L,
                    text = "Second simultaneous line",
                    translation = "内联译文",
                    endMs = 8_000L,
                ),
                TimedLyricLine(
                    startMs = 12_500L,
                    text = "Offset seconds & \uD83C\uDFB5 \"quoted\"",
                ),
            ),
            document.lines,
        )
    }

    @Test
    fun handlesMixedSpaceBetweenSpansAndIgnoresPrettyPrintIndentation() {
        val raw = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p begin="1s" end="3s"><span begin="1s" end="2s">Hello</span> <span begin="2s" end="3s">world</span></p>
                  <p begin="4s" end="6s">
                    <span begin="4s" end="5s">阿</span>
                    <span begin="5s" end="6s">楚</span>
                  </p>
                  <p begin="7s" end="9s">Intro <span begin="7.5s" end="8s">go</span>, <span begin="8.2s" end="9s">now</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val document = assertIs<LyricsDocument.Timed>(LyricsParser.parse(raw))
        assertEquals(
            listOf(
                TimedLyricLine(
                    startMs = 1_000L,
                    text = "Hello world",
                    segments = listOf(
                        LyricSegment(1_000L, "Hello ", 2_000L),
                        LyricSegment(2_000L, "world", 3_000L),
                    ),
                    endMs = 3_000L,
                ),
                TimedLyricLine(
                    startMs = 4_000L,
                    text = "阿楚",
                    segments = listOf(
                        LyricSegment(4_000L, "阿", 5_000L),
                        LyricSegment(5_000L, "楚", 6_000L),
                    ),
                    endMs = 6_000L,
                ),
                TimedLyricLine(
                    startMs = 7_000L,
                    text = "Intro go, now",
                    segments = listOf(
                        LyricSegment(7_000L, "Intro ", 7_500L),
                        LyricSegment(7_500L, "go", 8_000L),
                        LyricSegment(8_000L, ", ", 8_200L),
                        LyricSegment(8_200L, "now", 9_000L),
                    ),
                    endMs = 9_000L,
                ),
            ),
            document.lines,
        )
        for (line in document.lines) {
            assertEquals(line.segments.size, line.resolveSegmentTimings().size)
        }
    }

    @Test
    fun supportsPrefixedNamespacesBomCommentsAndClockTimeVariants() {
        val raw = "\uFEFF<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<!-- comment -->\n" +
            "<tt:tt xmlns:tt=\"http://www.w3.org/ns/ttml\" xmlns:m=\"http://www.w3.org/ns/ttml#metadata\" xmlns:a=\"http://music.apple.com/lyric-ttml-internal\">" +
            "<tt:head><tt:metadata><a:iTunesMetadata><a:translations><a:translation><a:text for=\"K1\">译文</a:text></a:translation></a:translations></a:iTunesMetadata></tt:metadata></tt:head>" +
            "<tt:body><tt:div>" +
            "<tt:p begin=\"0.5m\" dur=\"250ms\" a:key=\"K1\"><tt:span begin=\"30s\" end=\"30.25s\">Go</tt:span><tt:span m:role=\"x-bg\">no</tt:span></tt:p>" +
            "<tt:p begin=\"0.29s\" end=\"1.14s\">Exact</tt:p>" +
            "<tt:p begin=\"1h\" end=\"01:00:02.500\">Late</tt:p>" +
            "</tt:div></tt:body></tt:tt>"

        val document = assertIs<LyricsDocument.Timed>(LyricsParser.parse(raw))
        assertEquals(
            listOf(
                TimedLyricLine(
                    startMs = 290L,
                    text = "Exact",
                    endMs = 1_140L,
                ),
                TimedLyricLine(
                    startMs = 30_000L,
                    text = "Go",
                    translation = "译文",
                    segments = listOf(LyricSegment(30_000L, "Go", 30_250L)),
                    endMs = 30_250L,
                ),
                TimedLyricLine(
                    startMs = 3_600_000L,
                    text = "Late",
                    endMs = 3_602_500L,
                ),
            ),
            document.lines,
        )
    }

    @Test
    fun fallsBackToPlainOrEmptyForUntimedTtmlDoctypeAndMalformedXml() {
        val untimed = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><div><p>Line one</p><p>Line two</p></div></body>
            </tt>
        """.trimIndent()
        assertEquals(LyricsDocument.Plain(listOf("Line one", "Line two")), LyricsParser.parse(untimed))

        val emptyTtml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div/></body></tt>"""
        assertEquals(LyricsDocument.Empty, LyricsParser.parse(emptyTtml))

        val withDoctype = """
            <!DOCTYPE tt [ <!ENTITY xxe "boom"> ]>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><p begin="1s" end="2s">&xxe; safe</p></body>
            </tt>
        """.trimIndent()
        assertEquals(
            LyricsDocument.Timed(listOf(TimedLyricLine(1_000L, "&xxe; safe", endMs = 2_000L))),
            LyricsParser.parse(withDoctype),
        )

        val broken = """<tt xmlns="http://www.w3.org/ns/ttml"><body><p begin="1s">unclosed"""
        assertEquals(LyricsDocument.Plain(listOf(broken)), LyricsParser.parse(broken))
    }

    @Test
    fun sortsLinesByStartTimeAndDerivesParagraphTimingFromSpans() {
        val raw = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body>
                <div>
                  <p><span begin="00:05.000" end="00:06.000">Later</span></p>
                  <p><span begin="00:02.000" end="00:03.500">Earlier</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val document = assertIs<LyricsDocument.Timed>(LyricsParser.parse(raw))
        assertEquals(
            listOf(
                TimedLyricLine(
                    startMs = 2_000L,
                    text = "Earlier",
                    segments = listOf(LyricSegment(2_000L, "Earlier", 3_500L)),
                    endMs = 3_500L,
                ),
                TimedLyricLine(
                    startMs = 5_000L,
                    text = "Later",
                    segments = listOf(LyricSegment(5_000L, "Later", 6_000L)),
                    endMs = 6_000L,
                ),
            ),
            document.lines,
        )
    }
}
