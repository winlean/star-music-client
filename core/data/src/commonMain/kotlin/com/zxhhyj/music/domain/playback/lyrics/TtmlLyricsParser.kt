package com.zxhhyj.music.domain.playback.lyrics

import kotlin.math.roundToLong

/**
 * 零依赖的 TTML（含 Apple Music / AMLL 扩展命名空间）歌词解析器。
 * 仅保留主歌词与翻译（跳过 `x-bg` 和声与 `x-roman` 音译），输出统一的 [LyricsDocument]。
 *
 * Zero-dependency TTML lyrics parser (including Apple Music / AMLL metadata extensions).
 * Keeps main lyrics and translations while skipping `x-bg` backing vocals and `x-roman` romanizations.
 */
internal object TtmlLyricsParser {
    private const val TTML_NS = "http://www.w3.org/ns/ttml"
    private const val TTM_NS = "http://www.w3.org/ns/ttml#metadata"
    private const val ITUNES_NS = "http://music.apple.com/lyric-ttml-internal"
    private const val XML_NS = "http://www.w3.org/XML/1998/namespace"
    private const val MAX_DEPTH = 64

    /**
     * 当输入看起来并成功解析为 TTML 文档时返回解析结果；
     * 若并非 TTML 或 XML 严重损坏则返回 null，交由 LRC/纯文本解析器兜底。
     *
     * Returns a parsed document when [raw] is valid TTML, or null so callers fall back to LRC/plain parsing.
     */
    fun parse(raw: String): LyricsDocument? {
        if (!hasLeadingTtmlRoot(raw)) return null
        val root = MiniXmlParser.parse(raw) ?: return null
        if (root.localName != "tt") return null
        val body = root.children.firstOrNull { it is XmlNode.Element && it.localName == "body" } as? XmlNode.Element
        val looksLikeTtml = body != null || root.hasTtmlNamespace()
        if (!looksLikeTtml) return null
        if (body == null) return LyricsDocument.Empty

        val headTranslations = extractHeadTranslations(root)
        val timedLines = mutableListOf<TimedLyricLine>()
        val plainLines = mutableListOf<String>()
        val rootPreserveSpace = root.xmlSpacePreserve(parentPreserve = false)
        val bodyPreserveSpace = body.xmlSpacePreserve(parentPreserve = rootPreserveSpace)

        collectParagraphs(
            container = body,
            parentPreserveSpace = bodyPreserveSpace,
            headTranslations = headTranslations,
            timedLines = timedLines,
            plainLines = plainLines,
        )

        return when {
            timedLines.isNotEmpty() -> LyricsDocument.Timed(timedLines.sortedBy { it.startMs })
            plainLines.isNotEmpty() -> LyricsDocument.Plain(plainLines)
            else -> LyricsDocument.Empty
        }
    }

    /** 快速拒绝非 XML 或非 `<tt>` 根标签的输入，避免影响 LRC 与纯文本解析。 */
    private fun hasLeadingTtmlRoot(raw: String): Boolean {
        var i = skipXmlWhitespace(raw, 0)
        if (i >= raw.length || raw[i] != '<') return false
        while (i < raw.length) {
            i = skipXmlWhitespace(raw, i)
            if (i >= raw.length || raw[i] != '<') return false
            when {
                raw.startsWith("<?", i) -> {
                    val end = raw.indexOf("?>", i + 2)
                    if (end < 0) return false
                    i = end + 2
                }
                raw.startsWith("<!--", i) -> {
                    val end = raw.indexOf("-->", i + 4)
                    if (end < 0) return false
                    i = end + 3
                }
                raw.startsWith("<!DOCTYPE", i) -> {
                    val end = skipDoctype(raw, i + 9)
                    if (end < 0) return false
                    i = end
                }
                raw.startsWith("<!", i) || raw.startsWith("</", i) -> return false
                else -> {
                    val nameStart = i + 1
                    var nameEnd = nameStart
                    while (nameEnd < raw.length && isXmlNameChar(raw[nameEnd])) nameEnd++
                    if (nameEnd == nameStart) return false
                    val fullName = raw.substring(nameStart, nameEnd)
                    val localName = fullName.substringAfter(':')
                    if (localName != "tt") return false
                    if (nameEnd >= raw.length) return false
                    val next = raw[nameEnd]
                    return isXmlWhitespace(next) || next == '>' || next == '/'
                }
            }
        }
        return false
    }

    private fun extractHeadTranslations(root: XmlNode.Element): Map<String, String> {
        val head = root.childElements().firstOrNull { it.localName == "head" } ?: return emptyMap()
        val result = linkedMapOf<String, String>()
        for (metadata in head.childElements().filter { it.localName == "metadata" }) {
            for (itunesMeta in metadata.childElements().filter { it.isItunesElement("iTunesMetadata") }) {
                for (translations in itunesMeta.childElements().filter { it.localName == "translations" }) {
                    // 同一 key 仅保留首个翻译版本，避免混拼多语种译文。
                    for (translation in translations.childElements().filter { it.localName == "translation" }) {
                        for (textNode in translation.childElements().filter { it.localName == "text" }) {
                            val key = textNode.attribute("for")?.trim().orEmpty()
                            if (key.isEmpty() || result.containsKey(key)) continue
                            val value = collectSimpleText(
                                element = textNode,
                                parentPreserveSpace = textNode.xmlSpacePreserve(parentPreserve = false),
                                collapseLineBreaks = true,
                            )
                            if (value.isNotEmpty()) result[key] = value
                        }
                    }
                }
            }
        }
        return result
    }

    private fun collectParagraphs(
        container: XmlNode.Element,
        parentPreserveSpace: Boolean,
        headTranslations: Map<String, String>,
        timedLines: MutableList<TimedLyricLine>,
        plainLines: MutableList<String>,
    ) {
        for (child in container.childElements()) {
            val role = child.ttmRole()
            if (shouldSkipRole(role)) continue
            val preserveSpace = child.xmlSpacePreserve(parentPreserveSpace)
            when (child.localName) {
                "p" -> parseParagraph(child, preserveSpace, headTranslations)?.let { parsed ->
                    when (parsed) {
                        is ParsedParagraph.Timed -> timedLines += parsed.line
                        is ParsedParagraph.Plain -> plainLines += parsed.text
                    }
                }
                "div" -> collectParagraphs(child, preserveSpace, headTranslations, timedLines, plainLines)
            }
        }
    }

    private fun parseParagraph(
        paragraph: XmlNode.Element,
        preserveSpace: Boolean,
        headTranslations: Map<String, String>,
    ): ParsedParagraph? {
        val rawBegin = paragraph.attribute("begin")?.let(::parseTtmlTimeMs)
        val rawEnd = resolveEndTime(paragraph, rawBegin)
        val pieces = mutableListOf<RawPiece>()
        val inlineTranslations = linkedMapOf<String, StringBuilder>()
        var firstTranslationLang: String? = null

        fun collectContent(
            element: XmlNode.Element,
            inheritedPreserve: Boolean,
            inheritedBegin: Long?,
            inheritedEnd: Long?,
        ) {
            val currentPreserve = element.xmlSpacePreserve(inheritedPreserve)
            for (node in element.children) {
                when (node) {
                    is XmlNode.Text -> {
                        val normalized = normalizeTextNode(node.value, currentPreserve)
                        if (normalized.isNotEmpty()) {
                            pieces += RawPiece(
                                text = normalized,
                                startMs = inheritedBegin,
                                endMs = inheritedEnd,
                                isTimed = inheritedBegin != null,
                            )
                        }
                    }
                    is XmlNode.Element -> {
                        if (node.localName == "br") {
                            pieces += RawPiece(
                                text = "\n",
                                startMs = inheritedBegin,
                                endMs = inheritedEnd,
                                isTimed = inheritedBegin != null,
                            )
                            continue
                        }
                        val role = node.ttmRole()
                        if (shouldSkipRole(role)) continue
                        if (role == "x-translation") {
                            val lang = node.xmlLang()?.trim()?.lowercase().orEmpty()
                            if (firstTranslationLang == null) firstTranslationLang = lang
                            if (lang == firstTranslationLang) {
                                val text = collectSimpleText(
                                    element = node,
                                    parentPreserveSpace = node.xmlSpacePreserve(currentPreserve),
                                    collapseLineBreaks = true,
                                )
                                if (text.isNotEmpty()) {
                                    val buffer = inlineTranslations.getOrPut(lang) { StringBuilder() }
                                    if (buffer.isNotEmpty()) buffer.append(' ')
                                    buffer.append(text)
                                }
                            }
                            continue
                        }
                        val childBegin = node.attribute("begin")?.let(::parseTtmlTimeMs) ?: inheritedBegin
                        val childEnd = resolveEndTime(node, childBegin) ?: inheritedEnd
                        collectContent(node, currentPreserve, childBegin, childEnd)
                    }
                }
            }
        }

        collectContent(
            element = paragraph,
            inheritedPreserve = preserveSpace,
            inheritedBegin = null,
            inheritedEnd = null,
        )

        val trimmedPieces = trimEdgePieces(pieces)
        if (trimmedPieces.isEmpty()) return null

        val translation = inlineTranslations.values.firstOrNull()?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: paragraph.itunesKey()?.let { key -> headTranslations[key] }

        val firstTimed = trimmedPieces.firstOrNull { it.isTimed && it.startMs != null }
        val lineStartMs = rawBegin ?: firstTimed?.startMs
        if (lineStartMs == null) {
            val plainText = trimmedPieces.joinToString(separator = "") { it.text }.trim()
            return plainText.takeIf { it.isNotEmpty() }?.let(ParsedParagraph::Plain)
        }

        val lastTimedEnd = trimmedPieces.lastOrNull { it.isTimed }?.endMs
        val lineEndMs = (rawEnd ?: lastTimedEnd)?.coerceAtLeast(lineStartMs)

        if (firstTimed == null) {
            val plainText = trimmedPieces.joinToString(separator = "") { it.text }.trim()
            if (plainText.isEmpty()) return null
            return ParsedParagraph.Timed(
                TimedLyricLine(
                    startMs = lineStartMs,
                    text = plainText,
                    translation = translation,
                    endMs = lineEndMs,
                ),
            )
        }

        val segments = buildAlignedSegments(trimmedPieces, lineStartMs)
        val text = segments.joinToString(separator = "") { it.text }
        if (text.isEmpty()) return null
        return ParsedParagraph.Timed(
            TimedLyricLine(
                startMs = lineStartMs,
                text = text,
                translation = translation,
                segments = segments,
                endMs = lineEndMs,
            ),
        )
    }

    /**
     * 将混合了 timed span、untimed 文本与段间空白的碎片整理为与 [TimedLyricLine.text]
     * 严格对齐且 `startMs` 单调不减的 [LyricSegment] 列表。
     */
    private fun buildAlignedSegments(
        pieces: List<RawPiece>,
        lineStartMs: Long,
    ): List<LyricSegment> {
        val result = mutableListOf<LyricSegment>()
        var previousStart = lineStartMs

        for (index in pieces.indices) {
            val piece = pieces[index]
            if (piece.text.isEmpty()) continue
            if (piece.text.isBlank()) {
                if (result.isNotEmpty()) {
                    val last = result.last()
                    result[result.lastIndex] = last.copy(text = last.text + piece.text)
                }
                continue
            }

            // 将非首段的前导空白挂到上一段尾部，避免高亮扫光停留在段首空格上。
            val leadingSpaceLen = piece.text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val coreText = if (leadingSpaceLen > 0 && result.isNotEmpty()) {
                val last = result.last()
                result[result.lastIndex] = last.copy(text = last.text + piece.text.substring(0, leadingSpaceLen))
                piece.text.substring(leadingSpaceLen)
            } else {
                piece.text
            }
            if (coreText.isEmpty()) continue

            if (!piece.isTimed || piece.startMs == null) {
                if (result.isEmpty()) {
                    val nextTimedStart = findNextTimedStart(pieces, index + 1)
                    val end = nextTimedStart?.coerceAtLeast(lineStartMs)
                    result += LyricSegment(startMs = lineStartMs, text = coreText, endMs = end)
                    previousStart = lineStartMs
                } else {
                    val prev = result.last()
                    val nextTimedStart = findNextTimedStart(pieces, index + 1)
                    if (prev.endMs != null && nextTimedStart != null && nextTimedStart > prev.endMs) {
                        val start = prev.endMs.coerceAtLeast(previousStart)
                        val end = nextTimedStart.coerceAtLeast(start)
                        result += LyricSegment(startMs = start, text = coreText, endMs = end)
                        previousStart = start
                    } else {
                        result[result.lastIndex] = prev.copy(text = prev.text + coreText)
                    }
                }
                continue
            }

            val start = piece.startMs.coerceAtLeast(previousStart)
            val end = piece.endMs?.coerceAtLeast(start)
            result += LyricSegment(startMs = start, text = coreText, endMs = end)
            previousStart = start
        }

        return result
    }

    private fun findNextTimedStart(pieces: List<RawPiece>, fromIndex: Int): Long? {
        for (index in fromIndex until pieces.size) {
            val candidate = pieces[index]
            if (candidate.isTimed && candidate.startMs != null && candidate.text.isNotBlank()) {
                return candidate.startMs
            }
        }
        return null
    }

    private fun trimEdgePieces(pieces: List<RawPiece>): List<RawPiece> {
        val firstNonBlank = pieces.indexOfFirst { it.text.isNotBlank() }
        if (firstNonBlank < 0) return emptyList()
        val lastNonBlank = pieces.indexOfLast { it.text.isNotBlank() }
        val trimmed = ArrayList<RawPiece>(lastNonBlank - firstNonBlank + 1)
        for (index in firstNonBlank..lastNonBlank) {
            var piece = pieces[index]
            if (index == firstNonBlank) {
                val startTrimmed = piece.text.trimStart()
                piece = piece.copy(text = startTrimmed)
            }
            if (index == lastNonBlank) {
                val endTrimmed = piece.text.trimEnd()
                piece = piece.copy(text = endTrimmed)
            }
            if (piece.text.isNotEmpty()) trimmed += piece
        }
        return trimmed
    }

    private fun collectSimpleText(
        element: XmlNode.Element,
        parentPreserveSpace: Boolean,
        collapseLineBreaks: Boolean,
    ): String {
        val preserveSpace = element.xmlSpacePreserve(parentPreserveSpace)
        val builder = StringBuilder()
        fun walk(node: XmlNode.Element, preserve: Boolean) {
            for (child in node.children) {
                when (child) {
                    is XmlNode.Text -> {
                        val normalized = normalizeTextNode(child.value, preserve)
                        if (normalized.isNotEmpty()) builder.append(normalized)
                    }
                    is XmlNode.Element -> {
                        if (child.localName == "br") {
                            builder.append(if (collapseLineBreaks) ' ' else '\n')
                            continue
                        }
                        if (shouldSkipRole(child.ttmRole())) continue
                        walk(child, child.xmlSpacePreserve(preserve))
                    }
                }
            }
        }
        walk(element, preserveSpace)
        return builder.toString().trim()
    }

    /**
     * 规范化文本节点空白：
     * - `xml:space="preserve"` 时原样保留；
     * - 仅含空白且包含换行符的节点视为 XML 排版缩进，直接跳过（避免格式化 CJK `<span>` 之间插入多余空格）；
     * - 其余空白折叠为单个空格。
     */
    private fun normalizeTextNode(raw: String, preserveSpace: Boolean): String {
        if (raw.isEmpty()) return ""
        if (preserveSpace) return raw
        var allWhitespace = true
        var hasNewline = false
        for (ch in raw) {
            if (ch == '\n' || ch == '\r') hasNewline = true
            else if (!ch.isWhitespace()) {
                allWhitespace = false
                break
            }
        }
        if (allWhitespace) return if (hasNewline) "" else " "
        val out = StringBuilder(raw.length)
        var pendingSpace = false
        for (ch in raw) {
            if (ch.isWhitespace()) {
                pendingSpace = true
            } else {
                if (pendingSpace) {
                    out.append(' ')
                    pendingSpace = false
                }
                out.append(ch)
            }
        }
        if (pendingSpace) out.append(' ')
        return out.toString()
    }

    private fun shouldSkipRole(role: String?): Boolean {
        if (role == null) return false
        return role == "x-bg" || role == "x-roman"
    }

    private fun resolveEndTime(element: XmlNode.Element, beginMs: Long?): Long? {
        element.attribute("end")?.let(::parseTtmlTimeMs)?.let { return it }
        val durationMs = element.attribute("dur")?.let(::parseTtmlTimeMs) ?: return null
        val start = beginMs ?: return null
        return if (Long.MAX_VALUE - start < durationMs) Long.MAX_VALUE else start + durationMs
    }

    /**
     * 解析 TTML 时间表达式为毫秒：
     * - 时钟时间：`HH:MM:SS(.f...)` 或 `MM:SS(.f...)`
     * - 偏移时间：`<number>h` / `<number>m` / `<number>s` / `<number>ms`
     */
    internal fun parseTtmlTimeMs(raw: String): Long? {
        val value = raw.trim()
        if (value.isEmpty() || value.startsWith('-')) return null
        if (':' in value) return parseClockTimeMs(value)
        return parseOffsetTimeMs(value)
    }

    private fun parseClockTimeMs(value: String): Long? {
        val parts = value.split(':')
        if (parts.size != 2 && parts.size != 3) return null
        val hours = if (parts.size == 3) parts[0].toNonNegativeLong() ?: return null else 0L
        val minutesText = if (parts.size == 3) parts[1] else parts[0]
        val secondsText = parts.last()
        val minutes = minutesText.toNonNegativeLong() ?: return null
        if (parts.size == 3 && minutes >= 60L) return null
        val dotIndex = secondsText.indexOf('.')
        val wholeSecondsText = if (dotIndex >= 0) secondsText.substring(0, dotIndex) else secondsText
        val fractionText = if (dotIndex >= 0) secondsText.substring(dotIndex + 1) else ""
        if (dotIndex >= 0 && fractionText.isEmpty()) return null
        val seconds = wholeSecondsText.toNonNegativeLong() ?: return null
        if (seconds >= 60L) return null
        if (fractionText.any { it !in '0'..'9' }) return null
        val millis = if (fractionText.isEmpty()) {
            0L
        } else {
            fractionText.take(3).padEnd(3, '0').toLong()
        }
        val totalMinutes = safeAdd(safeMul(hours, 60L) ?: return null, minutes) ?: return null
        val totalSeconds = safeAdd(safeMul(totalMinutes, 60L) ?: return null, seconds) ?: return null
        return safeAdd(safeMul(totalSeconds, 1_000L) ?: return null, millis)
    }

    private fun parseOffsetTimeMs(value: String): Long? {
        val (numberText, multiplier) = when {
            value.endsWith("ms") -> value.dropLast(2) to 1.0
            value.endsWith("h") -> value.dropLast(1) to 3_600_000.0
            value.endsWith("m") -> value.dropLast(1) to 60_000.0
            value.endsWith("s") -> value.dropLast(1) to 1_000.0
            else -> return null
        }
        if (numberText.isEmpty() || !numberText.first().isDigit() || numberText.endsWith('.')) return null
        var dotSeen = false
        for (ch in numberText) {
            if (ch == '.') {
                if (dotSeen) return null
                dotSeen = true
            } else if (ch !in '0'..'9') {
                return null
            }
        }
        val amount = numberText.toDoubleOrNull() ?: return null
        if (!amount.isFinite() || amount < 0.0) return null
        val millis = amount * multiplier
        if (!millis.isFinite() || millis > 9_000_000_000_000_000.0) return null
        return millis.roundToLong()
    }

    private fun String.toNonNegativeLong(): Long? {
        if (isEmpty() || any { it !in '0'..'9' }) return null
        return toLongOrNull()
    }

    private fun safeMul(a: Long, b: Long): Long? {
        if (a == 0L || b == 0L) return 0L
        return if (a > Long.MAX_VALUE / b) null else a * b
    }

    private fun safeAdd(a: Long, b: Long): Long? = if (Long.MAX_VALUE - a < b) null else a + b

    private fun XmlNode.Element.hasTtmlNamespace(): Boolean {
        if (namespaceUri.equals(TTML_NS, ignoreCase = true)) return true
        return attributes.any { attr ->
            (attr.name == "xmlns" || attr.name.startsWith("xmlns:")) &&
                attr.value.contains("ttml", ignoreCase = true)
        }
    }

    private fun XmlNode.Element.isItunesElement(targetLocalName: String): Boolean {
        if (localName != targetLocalName) return false
        return namespaceUri == null || namespaceUri == ITUNES_NS || prefix == "itunes"
    }

    private fun XmlNode.Element.attribute(localName: String): String? =
        attributes.firstOrNull { it.localName == localName && it.prefix == null }?.value

    private fun XmlNode.Element.namespacedAttribute(nsUri: String, fallbackPrefix: String, localName: String): String? =
        attributes.firstOrNull { attr ->
            attr.localName == localName && (attr.namespaceUri == nsUri || (attr.namespaceUri == null && attr.prefix == fallbackPrefix))
        }?.value

    private fun XmlNode.Element.ttmRole(): String? =
        namespacedAttribute(TTM_NS, "ttm", "role")?.trim()?.lowercase()

    private fun XmlNode.Element.itunesKey(): String? =
        namespacedAttribute(ITUNES_NS, "itunes", "key")?.trim()?.takeIf { it.isNotEmpty() }

    private fun XmlNode.Element.xmlLang(): String? =
        namespacedAttribute(XML_NS, "xml", "lang")

    private fun XmlNode.Element.xmlSpacePreserve(parentPreserve: Boolean): Boolean =
        when (namespacedAttribute(XML_NS, "xml", "space")?.trim()) {
            "preserve" -> true
            "default" -> false
            else -> parentPreserve
        }

    private fun XmlNode.Element.childElements(): Sequence<XmlNode.Element> =
        children.asSequence().filterIsInstance<XmlNode.Element>()

    private sealed interface ParsedParagraph {
        data class Timed(val line: TimedLyricLine) : ParsedParagraph
        data class Plain(val text: String) : ParsedParagraph
    }

    private data class RawPiece(
        val text: String,
        val startMs: Long?,
        val endMs: Long?,
        val isTimed: Boolean,
    )

    private data class XmlAttribute(
        val name: String,
        val prefix: String?,
        val localName: String,
        val value: String,
        val namespaceUri: String?,
    )

    private sealed interface XmlNode {
        data class Text(val value: String) : XmlNode
        class Element(
            val name: String,
            val prefix: String?,
            val localName: String,
            val namespaceUri: String?,
            val attributes: List<XmlAttribute>,
            val namespaces: Map<String, String>,
            val children: MutableList<XmlNode> = mutableListOf(),
        ) : XmlNode
    }

    /** 迭代式轻量 XML 解析器，不依赖 JVM/平台 API，且不展开 DTD 实体。 */
    private object MiniXmlParser {
        fun parse(input: String): XmlNode.Element? {
            val stack = ArrayDeque<XmlNode.Element>()
            var root: XmlNode.Element? = null
            var i = 0

            while (i < input.length) {
                val lt = input.indexOf('<', i)
                if (lt < 0) {
                    if (stack.isNotEmpty() && i < input.length) {
                        val decoded = decodeXmlEntities(input.substring(i))
                        if (decoded.isNotEmpty()) stack.last().children += XmlNode.Text(decoded)
                    } else if (i < input.length && input.substring(i).any { !isXmlWhitespace(it) }) {
                        return null
                    }
                    break
                }

                if (lt > i) {
                    val segment = input.substring(i, lt)
                    if (stack.isNotEmpty()) {
                        val decoded = decodeXmlEntities(segment)
                        if (decoded.isNotEmpty()) stack.last().children += XmlNode.Text(decoded)
                    } else if (segment.any { !isXmlWhitespace(it) }) {
                        return null
                    }
                }

                when {
                    input.startsWith("<!--", lt) -> {
                        val end = input.indexOf("-->", lt + 4)
                        if (end < 0) return null
                        i = end + 3
                    }
                    input.startsWith("<![CDATA[", lt) -> {
                        val end = input.indexOf("]]>", lt + 9)
                        if (end < 0) return null
                        if (stack.isNotEmpty() && end > lt + 9) {
                            stack.last().children += XmlNode.Text(input.substring(lt + 9, end))
                        } else if (stack.isEmpty()) {
                            return null
                        }
                        i = end + 3
                    }
                    input.startsWith("<?", lt) -> {
                        val end = input.indexOf("?>", lt + 2)
                        if (end < 0) return null
                        i = end + 2
                    }
                    input.startsWith("<!DOCTYPE", lt) -> {
                        if (root != null || stack.isNotEmpty()) return null
                        val end = skipDoctype(input, lt + 9)
                        if (end < 0) return null
                        i = end
                    }
                    input.startsWith("</", lt) -> {
                        var cursor = lt + 2
                        val nameStart = cursor
                        while (cursor < input.length && isXmlNameChar(input[cursor])) cursor++
                        if (cursor == nameStart) return null
                        val closeName = input.substring(nameStart, cursor)
                        cursor = skipXmlWhitespace(input, cursor)
                        if (cursor >= input.length || input[cursor] != '>') return null
                        val open = stack.removeLastOrNull() ?: return null
                        if (open.name != closeName) return null
                        i = cursor + 1
                    }
                    else -> {
                        if (root != null && stack.isEmpty()) return null
                        if (stack.size >= MAX_DEPTH) return null
                        var cursor = lt + 1
                        val nameStart = cursor
                        while (cursor < input.length && isXmlNameChar(input[cursor])) cursor++
                        if (cursor == nameStart) return null
                        val tagName = input.substring(nameStart, cursor)

                        val rawAttrs = mutableListOf<Pair<String, String>>()
                        var selfClosing = false
                        while (true) {
                            cursor = skipXmlWhitespace(input, cursor)
                            if (cursor >= input.length) return null
                            val ch = input[cursor]
                            if (ch == '>') {
                                cursor++
                                break
                            }
                            if (ch == '/') {
                                if (cursor + 1 >= input.length || input[cursor + 1] != '>') return null
                                selfClosing = true
                                cursor += 2
                                break
                            }
                            val attrNameStart = cursor
                            while (cursor < input.length && isXmlNameChar(input[cursor])) cursor++
                            if (cursor == attrNameStart) return null
                            val attrName = input.substring(attrNameStart, cursor)
                            cursor = skipXmlWhitespace(input, cursor)
                            if (cursor >= input.length || input[cursor] != '=') return null
                            cursor = skipXmlWhitespace(input, cursor + 1)
                            if (cursor >= input.length) return null
                            val quote = input[cursor]
                            if (quote != '"' && quote != '\'') return null
                            val valueStart = cursor + 1
                            val valueEnd = input.indexOf(quote, valueStart)
                            if (valueEnd < 0) return null
                            val attrValue = decodeXmlEntities(input.substring(valueStart, valueEnd))
                            rawAttrs += attrName to attrValue
                            cursor = valueEnd + 1
                        }

                        val parentNamespaces = stack.lastOrNull()?.namespaces ?: mapOf("xml" to XML_NS)
                        var currentNamespaces: Map<String, String> = parentNamespaces
                        var mutableNamespaces: MutableMap<String, String>? = null
                        for ((name, value) in rawAttrs) {
                            if (name == "xmlns") {
                                val target = mutableNamespaces ?: HashMap(parentNamespaces).also {
                                    mutableNamespaces = it
                                    currentNamespaces = it
                                }
                                target[""] = value
                            } else if (name.startsWith("xmlns:")) {
                                val prefix = name.substring(6)
                                val target = mutableNamespaces ?: HashMap(parentNamespaces).also {
                                    mutableNamespaces = it
                                    currentNamespaces = it
                                }
                                target[prefix] = value
                            }
                        }

                        val elementPrefix = tagName.substringBefore(':', "").ifEmpty { null }
                        val elementLocal = tagName.substringAfter(':')
                        val elementNs = if (elementPrefix != null) currentNamespaces[elementPrefix] else currentNamespaces[""]

                        val attrs = ArrayList<XmlAttribute>(rawAttrs.size)
                        for ((name, value) in rawAttrs) {
                            val prefix = name.substringBefore(':', "").ifEmpty { null }
                            val local = name.substringAfter(':')
                            val nsUri = if (prefix != null && name != "xmlns" && !name.startsWith("xmlns:")) {
                                currentNamespaces[prefix]
                            } else {
                                null
                            }
                            attrs += XmlAttribute(name, prefix, local, value, nsUri)
                        }

                        val element = XmlNode.Element(
                            name = tagName,
                            prefix = elementPrefix,
                            localName = elementLocal,
                            namespaceUri = elementNs,
                            attributes = attrs,
                            namespaces = currentNamespaces,
                        )
                        if (stack.isNotEmpty()) {
                            stack.last().children += element
                        } else {
                            root = element
                        }
                        if (!selfClosing) {
                            stack.addLast(element)
                        }
                        i = cursor
                    }
                }
            }

            return if (stack.isEmpty()) root else null
        }
    }

    private fun skipDoctype(input: String, startIndex: Int): Int {
        var i = startIndex
        var bracketDepth = 0
        var quote: Char? = null
        while (i < input.length) {
            val ch = input[i]
            if (quote != null) {
                if (ch == quote) quote = null
            } else {
                when (ch) {
                    '"', '\'' -> quote = ch
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    '>' -> if (bracketDepth == 0) return i + 1
                }
            }
            i++
        }
        return -1
    }

    private fun decodeXmlEntities(input: String): String {
        if ('&' !in input) return input
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch != '&') {
                out.append(ch)
                i++
                continue
            }
            val semi = input.indexOf(';', i + 1)
            if (semi < 0) {
                out.append(input, i, input.length)
                break
            }
            val entity = input.substring(i + 1, semi)
            val decoded = resolveXmlEntity(entity)
            if (decoded != null) {
                out.append(decoded)
                i = semi + 1
            } else {
                out.append('&')
                i++
            }
        }
        return out.toString()
    }

    private fun resolveXmlEntity(entity: String): String? = when {
        entity == "amp" -> "&"
        entity == "lt" -> "<"
        entity == "gt" -> ">"
        entity == "quot" -> "\""
        entity == "apos" -> "'"
        entity.startsWith("#x") || entity.startsWith("#X") -> {
            entity.substring(2).toIntOrNull(16)?.let(::codePointToString)
        }
        entity.startsWith("#") -> {
            entity.substring(1).toIntOrNull(10)?.let(::codePointToString)
        }
        else -> null
    }

    private fun codePointToString(codePoint: Int): String? {
        if (codePoint !in 1..0x10FFFF || codePoint in 0xD800..0xDFFF) return null
        return if (codePoint <= 0xFFFF) {
            codePoint.toChar().toString()
        } else {
            val offset = codePoint - 0x10000
            val high = (0xD800 + (offset ushr 10)).toChar()
            val low = (0xDC00 + (offset and 0x3FF)).toChar()
            charArrayOf(high, low).concatToString()
        }
    }

    private fun skipXmlWhitespace(input: String, startIndex: Int): Int {
        var i = startIndex
        while (i < input.length && isXmlWhitespace(input[i])) i++
        return i
    }

    private fun isXmlWhitespace(ch: Char): Boolean = ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r'

    private fun isXmlNameChar(ch: Char): Boolean =
        ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '.' || ch == ':'
}
