package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import kotlin.math.roundToLong
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/** Parser for AMLL/Apple-style TTML lyrics. */
object AmllParser {
    data class ParseResult(
        val items: List<LyricItem>,
        val error: String? = null,
    )

    fun canParse(content: String): Boolean =
        content.contains(TTML_NAMESPACE) ||
            TTML_TAG.containsMatchIn(content) &&
            content.contains("ttm:role", ignoreCase = true)

    /** Compatibility API used by the existing lyric pipeline. */
    fun parse(content: String): List<LyricItem> = parseDetailed(content).items

    /** Parses AMLL while retaining parse errors for upper layers. */
    fun parseDetailed(content: String): ParseResult {
        if (content.isBlank() || !canParse(content)) return ParseResult(emptyList())

        return try {
            val document = newDocumentBuilder().parse(InputSource(StringReader(content)))
            val root = document.documentElement
                ?: return ParseResult(emptyList(), error = "Missing XML root element")
            val lines = parseBody(root, parseSidecars(root)).mapIndexed { index, item ->
                when (item) {
                    is LyricItem.NormalLyric -> item.copy(key = "$index:${item.key}")
                    is LyricItem.WordsLyric -> item.copy(key = "$index:${item.key}")
                }
            }
            ParseResult(lines)
        } catch (error: Exception) {
            ParseResult(emptyList(), error = error.message ?: error::class.simpleName)
        }
    }
}

// XML access

private const val TTML_NAMESPACE = "http://www.w3.org/ns/ttml"
private val TTML_TAG = Regex("<tt(?:\\s|>)", RegexOption.IGNORE_CASE)
private val WHITESPACE = Regex("\\s+")
private val NAMESPACE_BY_PREFIX = mapOf(
    "xml" to "http://www.w3.org/XML/1998/namespace",
    "ttm" to "http://www.w3.org/ns/ttml#metadata",
    "itunes" to "http://music.apple.com/lyric-ttml-internal",
    "amll" to "http://www.example.com/ns/amll",
    "tts" to "http://www.w3.org/ns/ttml#styling",
)

private fun newDocumentBuilder() =
    DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { isXIncludeAware = false }
        runCatching { isExpandEntityReferences = false }
    }.newDocumentBuilder()

private fun Element.name(): String = (localName ?: nodeName.substringAfter(':')).lowercase()

private fun Element.directElements(): List<Element> =
    (0 until childNodes.length)
        .map { childNodes.item(it) }
        .filterIsInstance<Element>()

private fun Element.descendants(name: String): List<Element> {
    val result = mutableListOf<Element>()
    fun visit(element: Element) {
        if (element.name() == name.lowercase()) result += element
        element.directElements().forEach(::visit)
    }
    visit(this)
    return result
}

private fun Element.attr(vararg names: String): String? {
    for (requested in names) {
        val prefix = requested.substringBefore(':', "").lowercase()
        val local = requested.substringAfter(':').lowercase()
        NAMESPACE_BY_PREFIX[prefix]?.let { namespace ->
            getAttributeNS(namespace, local).takeIf(String::isNotEmpty)?.let { return it }
        }
        getAttribute(requested).takeIf(String::isNotEmpty)?.let { return it }
    }

    for (index in 0 until attributes.length) {
        val attr = attributes.item(index)
        val local = (attr.localName ?: attr.nodeName.substringAfter(':')).lowercase()
        if (names.any { it.substringAfter(':').lowercase() == local }) return attr.nodeValue
    }
    return null
}

// Timing

private data class TimeRange(val start: Long?, val end: Long?)

private fun Element.timeRange(
    inheritedStart: Long? = null,
    inheritedEnd: Long? = null,
): TimeRange {
    val explicitStart = attr("begin")?.let(::parseTime)
    val duration = attr("dur")?.let(::parseTime)
    val explicitEnd = attr("end")?.let(::parseTime)
    val start = explicitStart ?: if (duration != null || explicitEnd != null) inheritedStart else null
    val end = explicitEnd ?: duration?.let { value -> start?.plus(value) } ?: inheritedEnd
    return TimeRange(start, end)
}

private fun parseTime(value: String): Long? {
    val clean = value.trim()
    if (clean.isEmpty()) return null
    val secondsValue = if (clean.endsWith('s', ignoreCase = true)) clean.dropLast(1) else clean

    return if (secondsValue.contains(':')) {
        val parts = secondsValue.split(':')
        if (parts.size !in 2..3) return null
        val seconds = parts.last().toDoubleOrNull() ?: return null
        val minutes = parts[parts.size - 2].toLongOrNull() ?: return null
        val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        ((hours * 3_600L + minutes * 60L + seconds) * 1_000.0).roundToLong()
    } else {
        val seconds = secondsValue.toDoubleOrNull() ?: return null
        (seconds * 1_000.0).roundToLong()
    }
}

private fun resolveStart(declared: Long?, child: Long?): Long? {
    if (child == null) return declared
    if (declared == null || declared == 0L || child < declared) return child
    return declared
}

// 外置译文按原文行的 itunes:key 关联，保留语言和逐字时间。
private typealias Translation = LyricItem.WordsLyric.Translation

private fun parseSidecars(root: Element): Map<String, List<Translation>> {
    val result = mutableMapOf<String, MutableList<Translation>>()
    for (translation in root.descendants("translation")) {
        val lang = translation.attr("xml:lang", "lang") ?: "unknown"
        for (text in translation.descendants("text")) {
            val key = text.attr("for")?.trim().orEmpty()
            if (key.isBlank()) continue
            val parsed = parseContent(text)
            if (parsed.text.isBlank() && parsed.words.isEmpty()) continue
            result.getOrPut(key) { mutableListOf() } += Translation(parsed.text, lang, parsed.words)
        }
    }
    return result
}

private data class ParsedContent(
    val text: String,
    val words: List<LyricItem.WordsLyric.WordWithTiming>,
    val translations: List<LyricItem.WordsLyric.Translation>,
    val backgrounds: List<ParsedContent>,
    val declaredStart: Long? = null,
    val declaredEnd: Long? = null,
)

private class ContentBuilder {
    val fullText = StringBuilder()
    val words = mutableListOf<LyricItem.WordsLyric.WordWithTiming>()
    val translations = mutableListOf<LyricItem.WordsLyric.Translation>()
    val backgrounds = mutableListOf<ParsedContent>()

    private fun parseRawText(raw: String?): Pair<String, Boolean>? {
        if (raw.isNullOrEmpty()) return null
        val formatting = raw.contains('\n') || raw.contains('\r')
        if (formatting && raw.trim().isEmpty()) return null
        val normalized = raw.replace(WHITESPACE, " ")
        return (if (formatting) normalized.trim() else normalized) to formatting
    }

    fun appendText(raw: String?) {
        val (value, formatting) = parseRawText(raw) ?: return
        if (value.isEmpty()) return
        fullText.append(value)
        if (!formatting && value.all { it.isWhitespace() }) markPreviousSpace()
    }

    fun addTimedWord(
        raw: String?,
        start: Long,
        end: Long,
    ) {
        val (value, formatting) = parseRawText(raw) ?: return
        fullText.append(value)

        val startsWithSpace = !formatting && value.firstOrNull()?.isWhitespace() == true
        val endsWithSpace = !formatting && value.lastOrNull()?.isWhitespace() == true
        if (startsWithSpace) markPreviousSpace()

        val clean = value.trim()
        if (clean.isEmpty()) {
            if (endsWithSpace) markPreviousSpace()
            return
        }

        words += LyricItem.WordsLyric.WordWithTiming(
            content = if (endsWithSpace) "$clean " else clean,
            startTime = start,
            endTime = maxOf(start, end),
        )
    }

    private fun markPreviousSpace() {
        val index = words.lastIndex
        if (index < 0) return
        val previous = words[index]
        if (!previous.content.endsWith(' ')) words[index] = previous.copy(content = "${previous.content} ")
    }
}

private fun parseBody(root: Element, sidecars: Map<String, List<Translation>>): List<LyricItem> {
    val body = root.descendants("body").firstOrNull() ?: return emptyList()
    val result = mutableListOf<LyricItem>()

    fun visit(element: Element, parent: TimeRange) {
        if (element.name() == "p") {
            val key = element.attr("itunes:key", "key").orEmpty()
            parseLine(element, parent, key, sidecars[key].orEmpty())?.let(result::add)
            return
        }
        val range = element.timeRange(parent.start, parent.end)
        val inherited = TimeRange(range.start ?: parent.start, range.end ?: parent.end)
        element.directElements().forEach { visit(it, inherited) }
    }

    visit(body, TimeRange(null, null))
    return result
}

private fun parseLine(
    element: Element,
    parent: TimeRange,
    key: String,
    sidecar: List<Translation>,
): LyricItem? {
    val range = element.timeRange(parent.start, parent.end)
    val parsed = parseContent(element, range.start ?: parent.start, range.end ?: parent.end)
    val words = parsed.words
    val translations = parsed.translations + sidecar
    // 和声可以早于主唱或延伸到句尾。仅有和声的行仍显示文字。
    val backgrounds = parsed.backgrounds.filter { it.text.isNotBlank() || it.words.isNotEmpty() }
    val text = parsed.text.trim().ifBlank {
        if (words.isEmpty()) backgrounds.joinToString(" ") { it.text.trim().trim('(', ')', '（', '）') } else ""
    }
    if (text.isBlank() && words.isEmpty()) return null
    val childStart = listOfNotNull(
        words.firstOrNull()?.startTime,
        backgrounds.mapNotNull { resolveStart(it.declaredStart, it.words.firstOrNull()?.startTime) }.minOrNull(),
    ).minOrNull()
    val start = resolveStart(range.start, childStart) ?: return null
    val lineKey = key.ifBlank { start.toString() }
    if (words.isEmpty() && backgrounds.isEmpty()) {
        return LyricItem.NormalLyric(
            content = text,
            translation = translations.firstOrNull()?.content,
            time = start,
            key = lineKey,
            translationVariants = translations,
        )
    }

    val end = backgrounds.fold(maxOf(start, range.end ?: start, words.lastOrNull()?.endTime ?: start)) { end, bg ->
        maxOf(end, bg.declaredEnd ?: end, bg.words.lastOrNull()?.endTime ?: end)
    }
    return LyricItem.WordsLyric(
        words = words,
        translation = translations,
        startTime = start,
        endTime = end,
        key = lineKey,
        translationVariants = translations,
        content = text.takeIf { it.isNotBlank() },
    )
}

private fun parseContent(
    element: Element,
    inheritedStart: Long? = null,
    inheritedEnd: Long? = null,
): ParsedContent {
    val range = element.timeRange(inheritedStart, inheritedEnd)
    val builder = ContentBuilder()
    walkChildren(
        element,
        builder,
        range.start ?: inheritedStart,
        range.end ?: inheritedEnd,
    )
    val declaredRange = element.timeRange(inheritedStart)
    return ParsedContent(
        text = builder.fullText.toString(),
        words = builder.words.toList(),
        translations = builder.translations.toList(),
        backgrounds = builder.backgrounds.toList(),
        declaredStart = declaredRange.start,
        declaredEnd = declaredRange.end,
    )
}

private fun walkChildren(
    parent: Element,
    builder: ContentBuilder,
    inheritedStart: Long?,
    inheritedEnd: Long?,
) {
    val children = parent.childNodes
    for (index in 0 until children.length) {
        val child = children.item(index)
        if (child is Element) walkElement(child, builder, inheritedStart, inheritedEnd)
        else if (child.nodeType == Node.TEXT_NODE) builder.appendText(child.nodeValue)
    }
}

private fun walkElement(
    element: Element,
    builder: ContentBuilder,
    inheritedStart: Long?,
    inheritedEnd: Long?,
) {
    when (element.attr("ttm:role", "role")) {
        "x-bg" -> builder.backgrounds += parseContent(
            element,
            inheritedStart,
            inheritedEnd,
        )
        "x-translation" ->
            inlineTranslation(element, inheritedStart, inheritedEnd)?.let { builder.translations += it }
        "x-roman" -> Unit
        else -> {
            if (element.attr("tts:ruby", "ruby") == "container") {
                parseRuby(element, builder, inheritedStart, inheritedEnd)
                return
            }

            val range = element.timeRange(inheritedStart, inheritedEnd)
            val childElements = element.directElements()
            if (childElements.isEmpty()) {
                if (range.start != null && range.end != null) {
                    builder.addTimedWord(element.textContent, range.start, range.end)
                } else {
                    builder.appendText(element.textContent)
                }
            } else {
                val beforeWords = builder.words.size
                val beforeText = builder.fullText.length
                walkChildren(
                    element,
                    builder,
                    range.start ?: inheritedStart,
                    range.end ?: inheritedEnd,
                )
                if (
                    builder.words.size == beforeWords &&
                    range.start != null &&
                    range.end != null &&
                    builder.fullText.length > beforeText
                ) {
                    // 只给本层新加入的正文计时，不能把译文、和声或罗马音再次拼入正文。
                    val text = builder.fullText.substring(beforeText)
                    builder.fullText.setLength(beforeText)
                    builder.addTimedWord(text, range.start, range.end)
                }
            }
        }
    }
}

private fun inlineTranslation(
    element: Element,
    inheritedStart: Long?,
    inheritedEnd: Long?,
): LyricItem.WordsLyric.Translation? {
    val parsed = parseContent(element, inheritedStart, inheritedEnd)
    if (parsed.text.isBlank() && parsed.words.isEmpty()) return null
    return LyricItem.WordsLyric.Translation(
        content = parsed.text.trim(),
        lang = element.attr("xml:lang", "lang") ?: "unknown",
        words = parsed.words,
    )
}

private fun parseRuby(
    element: Element,
    builder: ContentBuilder,
    inheritedStart: Long?,
    inheritedEnd: Long?,
) {
    val base = element.directElements()
        .firstOrNull { it.attr("tts:ruby", "ruby") == "base" }
    val baseText = base?.textContent.orEmpty()
    if (baseText.isBlank()) return

    val rubyAnnotations = element.directElements()
        .firstOrNull { it.attr("tts:ruby", "ruby") == "textContainer" }
        ?.let { container ->
            container.descendants("span").mapNotNull { rubyText ->
                if (rubyText.attr("tts:ruby", "ruby") != "text") return@mapNotNull null
                val range = rubyText.timeRange(inheritedStart, inheritedEnd)
                val start = range.start
                val end = range.end
                if (start == null || end == null || rubyText.textContent.isNullOrBlank()) return@mapNotNull null
                TimeRange(start, maxOf(start, end))
            }
        }
        .orEmpty()

    val declaredRange = element.timeRange(inheritedStart)
    val rubyStart = rubyAnnotations.mapNotNull { it.start }.minOrNull()
    val rubyEnd = rubyAnnotations.mapNotNull { it.end }.maxOrNull()
    val start = resolveStart(declaredRange.start, rubyStart)
    val end = listOfNotNull(declaredRange.end, rubyEnd)
        .maxOrNull()
        ?: inheritedEnd
    if (start != null && end != null) {
        builder.addTimedWord(baseText, start, end)
    } else {
        builder.appendText(baseText)
    }
}
