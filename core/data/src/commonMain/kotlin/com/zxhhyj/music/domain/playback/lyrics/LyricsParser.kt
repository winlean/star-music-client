package com.zxhhyj.music.domain.playback.lyrics

/** 播放器可显示的歌词内容，不依赖 UI 或媒体标签格式。/ Displayable lyrics, independent of the UI and media tag format. */
sealed interface LyricsDocument {
    data object Empty : LyricsDocument
    data class Plain(val lines: List<String>) : LyricsDocument
    data class Timed(val lines: List<TimedLyricLine>) : LyricsDocument {
        /** 选择最后一条已开始的歌词；未到首句时保留首行。/ Selects the last started line, or the first before playback reaches it. */
        fun activeLineIndex(playbackMs: Long): Int {
            if (lines.isEmpty()) return -1
            var first = 0
            var pastLast = lines.size
            while (first < pastLast) {
                val middle = first + (pastLast - first) / 2
                if (lines[middle].startMs <= playbackMs) first = middle + 1
                else pastLast = middle
            }
            return (first - 1).coerceAtLeast(0)
        }
    }
}

/** 同步歌词行及其可选的逐字段与结束时间。/ A synchronized line and its optional timed segments and end. */
data class TimedLyricLine(
    val startMs: Long,
    val text: String,
    val translation: String? = null,
    val segments: List<LyricSegment> = emptyList(),
    val endMs: Long? = null,
)

data class LyricSegment(val startMs: Long, val text: String)

/** 解析标准 LRC、行内时间戳和纯文本。/ Parses standard LRC, inline timestamps, and plain lyrics. */
object LyricsParser {
    private val timestamp = Regex("""([\[<])([0-9]{1,6}):([0-9]{1,2})(?:[.:]([0-9]{1,3}))?([\]>])""")
    private val metadata = Regex("""\[(ti|ar|al|by|au|la|re|ve|length|offset)\s*:\s*([^\]]*)\]""", RegexOption.IGNORE_CASE)

    fun parse(raw: String?): LyricsDocument {
        if (raw.isNullOrBlank()) return LyricsDocument.Empty
        val timed = mutableMapOf<Long, TimedLyricLine>()
        val plain = mutableListOf<String>()
        var offsetMs = 0L
        for (row in raw.removePrefix("\uFEFF").lineSequence()) {
            val line = row.trim()
            if (line.isEmpty() || line == "//") continue
            val tags = metadataTags(line)
            if (tags != null) {
                for (tag in tags) {
                    if (tag.groupValues[1].equals("offset", ignoreCase = true)) {
                        tag.groupValues[2].trim().toIntOrNull()?.let { offsetMs = it.toLong() }
                    }
                }
                continue
            }
            val entries = timedLines(line)
            if (entries == null) {
                plain += decodeText(line)
                continue
            }
            for (entry in entries) {
                val previous = timed[entry.startMs]
                if (previous == null) {
                    timed[entry.startMs] = entry
                } else if (previous.text != entry.text && previous.translation == null) {
                    timed[entry.startMs] = previous.copy(translation = entry.text)
                }
            }
        }
        if (timed.isEmpty()) return if (plain.isEmpty()) LyricsDocument.Empty else LyricsDocument.Plain(plain)
        return LyricsDocument.Timed(timed.values.sortedBy { it.startMs }.map { it.shiftBy(offsetMs) })
    }

    private fun metadataTags(line: String): List<MatchResult>? {
        var cursor = 0
        val tags = mutableListOf<MatchResult>()
        while (cursor < line.length) {
            val tag = metadata.matchAt(line, cursor) ?: return null
            tags += tag
            cursor = tag.range.last + 1
            while (cursor < line.length && line[cursor].isWhitespace()) cursor++
        }
        return tags
    }

    /** null 表示非时间行；空列表表示只有时间标签、没有正文。/ Null means an untimed row; an empty list means a timed row without text. */
    private fun timedLines(line: String): List<TimedLyricLine>? {
        if (line.first() != '[' && line.first() != '<') return null
        val markers = timestamp.findAll(line).mapNotNull(::marker).toList()
        if (markers.firstOrNull()?.start != 0) return null

        val anchorIndex = lastLeadingLineMarker(line, markers)
        val body = parseTimedBody(line, markers.subList(anchorIndex, markers.size)) ?: return emptyList()
        return markers.take(anchorIndex + 1).map { repeatAt -> body.shiftBy(repeatAt.timeMs - body.startMs) }
    }

    /** 连续的行首方括号代表重复整行；最后一个作为正文时间轴的基准。/ Leading square tags repeat the line; the last anchors the body timeline. */
    private fun lastLeadingLineMarker(line: String, markers: List<Marker>): Int {
        if (!markers.first().square) return 0
        for (index in 1 until markers.size) {
            val next = markers[index]
            val previous = markers[index - 1]
            val hasText = line.substring(previous.end, next.start).isNotBlank()
            if (!next.square || hasText) return index - 1
        }
        return markers.lastIndex
    }

    private fun parseTimedBody(line: String, markers: List<Marker>): TimedLyricLine? {
        val start = markers.first()
        val parts = markers.mapIndexed { index, mark ->
            val textEnd = markers.getOrNull(index + 1)?.start ?: line.length
            LyricSegment(mark.timeMs, decodeText(line.substring(mark.end, textEnd)))
        }
        val text = parts.joinToString(separator = "") { it.text }.trim()
        if (text.isEmpty() || text == "//") return null
        if (markers.size == 1 && start.square) return TimedLyricLine(start.timeMs, text)

        val firstText = parts.indexOfFirst { it.text.isNotBlank() }
        val lastText = parts.indexOfLast { it.text.isNotBlank() }
        val segments = buildList {
            var previousStart = start.timeMs
            for (index in firstText..lastText) {
                val part = parts[index]
                // 只去掉整行边缘的空白，保留逐字段之间的空格。/ Trim only the edges of the row, preserving spaces between segments.
                var segmentText = part.text
                if (index == firstText) segmentText = segmentText.trimStart()
                if (index == lastText) segmentText = segmentText.trimEnd()
                if (segmentText.isEmpty()) continue
                previousStart = part.startMs.coerceAtLeast(previousStart)
                add(LyricSegment(previousStart, segmentText))
            }
        }
        val endMs = parts.last().takeIf { lastText < parts.lastIndex && it.startMs >= segments.last().startMs }?.startMs
        return TimedLyricLine(start.timeMs, text, segments = segments, endMs = endMs)
    }

    private fun marker(match: MatchResult): Marker? {
        val (open, minutes, seconds, fraction, close) = match.destructured
        val square = open == "["
        if (square != (close == "]")) return null
        val second = seconds.toInt()
        if (second >= 60) return null
        val millis = if (fraction.isEmpty()) 0 else fraction.padEnd(3, '0').toInt()
        return Marker(match.range.first, match.range.last + 1, minutes.toLong() * 60_000 + second * 1_000 + millis, square)
    }

    private fun TimedLyricLine.shiftBy(offsetMs: Long): TimedLyricLine {
        if (offsetMs == 0L) return this
        fun shifted(timeMs: Long) = (timeMs + offsetMs).coerceAtLeast(0)
        return copy(
            startMs = shifted(startMs),
            segments = segments.map { it.copy(startMs = shifted(it.startMs)) },
            endMs = endMs?.let(::shifted),
        )
    }

    private fun decodeText(value: String): String = value.replace("&quot;", "\"")

    private data class Marker(val start: Int, val end: Int, val timeMs: Long, val square: Boolean)
}
