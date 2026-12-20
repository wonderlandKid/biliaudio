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
    data class Metadata(
        val language: String? = null,
        val timingMode: String? = null,
        val title: List<String> = emptyList(),
        val artists: List<String> = emptyList(),
        val album: List<String> = emptyList(),
        val isrc: List<String> = emptyList(),
        val songwriters: List<String> = emptyList(),
        val agents: List<LyricItem.Agent> = emptyList(),
        val platformIds: Map<String, List<String>> = emptyMap(),
        val rawProperties: Map<String, List<String>> = emptyMap(),
        val authorIds: List<String> = emptyList(),
        val authorNames: List<String> = emptyList(),
    )

    data class ParseResult(
        val items: List<LyricItem>,
        val metadata: Metadata = Metadata(),
        val warnings: List<String> = emptyList(),
        val error: String? = null,
    )

    fun canParse(content: String): Boolean =
        content.contains(TTML_NAMESPACE) ||
            TTML_TAG.containsMatchIn(content) &&
            content.contains("ttm:role", ignoreCase = true)

    /** Compatibility API used by the existing lyric pipeline. */
    fun parse(content: String): List<LyricItem> = parseDetailed(content).items

    /** Parses AMLL while retaining metadata and parse errors for upper layers. */
    fun parseDetailed(content: String): ParseResult {
        if (content.isBlank() || !canParse(content)) return ParseResult(emptyList())

        return try {
            val document = newDocumentBuilder().parse(InputSource(StringReader(content)))
            val root = document.documentElement
                ?: return ParseResult(emptyList(), error = "Missing XML root element")
            val metadata = parseMetadata(root)
            val sidecars = parseSidecars(root)
            val agents = metadata.agents.associateBy { it.id }
            val lines = parseBody(root, sidecars, agents).mapIndexed { index, item ->
                when (item) {
                    is LyricItem.NormalLyric -> item.copy(key = "$index:${item.key}")
                    is LyricItem.WordsLyric -> item.copy(key = "$index:${item.key}")
                }
            }
            val resolvedMetadata = metadata.copy(
                timingMode = metadata.timingMode ?: inferTimingMode(lines),
            )
            ParseResult(lines, resolvedMetadata)
        } catch (error: Exception) {
            ParseResult(emptyList(), error = error.message ?: error::class.simpleName)
        }
    }
}

// XML access

private const val TTML_NAMESPACE = "http://www.w3.org/ns/ttml"
private val TTML_TAG = Regex("<tt(?:\\s|>)", RegexOption.IGNORE_CASE)
private val WHITESPACE = Regex("\\s+")
private val AGENT_SEPARATOR = Regex("[\\s,]+")
private val BACKGROUND_OPEN = Regex("^\\s*[\\(（]+")
private val BACKGROUND_CLOSE = Regex("[\\)）]+\\s*$")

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

private fun isTrue(value: String?): Boolean = value.equals("true", ignoreCase = true) || value == "1"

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

// Metadata and sidecars

private data class SidecarEntry(
    val translations: List<LyricItem.WordsLyric.Translation> = emptyList(),
    val transliterations: List<LyricItem.WordsLyric.Translation> = emptyList(),
    val backgroundTranslations: List<LyricItem.WordsLyric.Translation> = emptyList(),
    val backgroundTransliterations: List<LyricItem.WordsLyric.Translation> = emptyList(),
)

private fun parseMetadata(root: Element): AmllParser.Metadata {
    val titles = root.descendants("title")
        .mapNotNull { it.textContent?.trim()?.takeIf(String::isNotEmpty) }
    val songwriters = root.descendants("songwriter")
        .mapNotNull { it.textContent?.trim()?.takeIf(String::isNotEmpty) }
    val agents = parseAgents(root)

    val metaValues = root.descendants("meta").mapNotNull { element ->
        val key = element.attr("amll:key", "key")?.trim().orEmpty()
        val value = element.attr("amll:value", "value")?.trim().orEmpty()
        if (key.isBlank() || value.isBlank()) null else key to value
    }
    fun values(key: String): List<String> =
        metaValues.filter { it.first == key }.map { it.second }.distinct()

    val platformIds = linkedMapOf<String, MutableList<String>>()
    val rawProperties = linkedMapOf<String, MutableList<String>>()
    metaValues.forEach { (key, value) ->
        when (key) {
            "ncmMusicId", "qqMusicId", "spotifyId", "appleMusicId" ->
                platformIds.getOrPut(key) { mutableListOf() } += value
            "musicName", "artists", "album", "isrc",
            "ttmlAuthorGithub", "ttmlAuthorGithubLogin" -> Unit
            else -> rawProperties.getOrPut(key) { mutableListOf() } += value
        }
    }

    return AmllParser.Metadata(
        language = root.attr("xml:lang", "lang"),
        timingMode = root.attr("itunes:timing", "timing"),
        title = (titles + values("musicName")).distinct(),
        artists = values("artists"),
        album = values("album"),
        isrc = values("isrc"),
        songwriters = songwriters.distinct(),
        authorIds = values("ttmlAuthorGithub"),
        authorNames = values("ttmlAuthorGithubLogin"),
        agents = agents,
        platformIds = platformIds.mapValues { it.value.distinct() },
        rawProperties = rawProperties.mapValues { it.value.distinct() },
    )
}

private fun inferTimingMode(items: List<LyricItem>): String? {
    if (items.isEmpty()) return null
    val hasWordTiming = items.any { item ->
        item is LyricItem.WordsLyric &&
            (item.words.size > 1 || item.accompaniment.any { it.words.size > 1 })
    }
    return if (hasWordTiming) "Word" else "Line"
}

private fun parseAgents(root: Element): List<LyricItem.Agent> =
    root.descendants("agent").mapIndexedNotNull { index, element ->
        val id = element.attr("xml:id", "id")?.trim().orEmpty()
        if (id.isBlank()) return@mapIndexedNotNull null
        val name =
            element.attr("name", "label")?.trim()?.takeIf(String::isNotEmpty)
                ?: element.descendants("name")
                    .firstOrNull()
                    ?.textContent
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
        LyricItem.Agent(
            id = id,
            type = element.attr("ttm:type", "type")?.trim()?.takeIf(String::isNotEmpty),
            name = name,
            order = index,
        )
    }

private class SidecarLists {
    val main = linkedMapOf<String, MutableList<LyricItem.WordsLyric.Translation>>()
    val background = linkedMapOf<String, MutableList<LyricItem.WordsLyric.Translation>>()
}

private fun parseSidecars(root: Element): Map<String, SidecarEntry> {
    val translations = SidecarLists()
    val transliterations = SidecarLists()
    root.descendants("translation").forEach { collectSidecar(it, translations) }
    root.descendants("transliteration").forEach { collectSidecar(it, transliterations) }

    val keys = (translations.main.keys + transliterations.main.keys +
        translations.background.keys + transliterations.background.keys).toSet()
    return keys.associateWith { key ->
        SidecarEntry(
            translations = translations.main[key].orEmpty(),
            transliterations = transliterations.main[key].orEmpty(),
            backgroundTranslations = translations.background[key].orEmpty(),
            backgroundTransliterations = transliterations.background[key].orEmpty(),
        )
    }
}

private fun collectSidecar(element: Element, target: SidecarLists) {
    val lang = element.attr("xml:lang", "lang") ?: "unknown"
    val type = element.attr("type")
    element.descendants("text").forEach { textElement ->
        val key = textElement.attr("for")?.trim().orEmpty()
        if (key.isBlank()) return@forEach
        val parsed = parseContent(textElement)
        if (parsed.text.isNotBlank() || parsed.words.isNotEmpty()) {
            target.main.getOrPut(key) { mutableListOf() } +=
                sidecarTranslation(parsed, lang, type, isBackground = false)
        }
        parsed.backgrounds.forEach { background ->
            if (background.text.isNotBlank() || background.words.isNotEmpty()) {
                target.background.getOrPut(key) { mutableListOf() } +=
                    sidecarTranslation(background, lang, type, isBackground = true)
            }
        }
    }
}

private fun sidecarTranslation(
    parsed: ParsedContent,
    lang: String,
    type: String?,
    isBackground: Boolean,
): LyricItem.WordsLyric.Translation =
    LyricItem.WordsLyric.Translation(
        content = parsed.text,
        lang = lang,
        words = parsed.words,
        type = type,
        isBackground = isBackground,
        segments = parsed.segments,
    )

// Body, lines and word timing

private data class ParsedContent(
    val text: String,
    val words: List<LyricItem.WordsLyric.WordWithTiming>,
    val translations: List<LyricItem.WordsLyric.Translation>,
    val transliterations: List<LyricItem.WordsLyric.Translation>,
    val backgrounds: List<ParsedContent>,
    val segments: List<String>,
    val declaredStart: Long? = null,
    val declaredEnd: Long? = null,
    val agent: String? = null,
)

private class ContentBuilder {
    val fullText = StringBuilder()
    val words = mutableListOf<LyricItem.WordsLyric.WordWithTiming>()
    val translations = mutableListOf<LyricItem.WordsLyric.Translation>()
    val transliterations = mutableListOf<LyricItem.WordsLyric.Translation>()
    val backgrounds = mutableListOf<ParsedContent>()
    val segments = mutableListOf<String>()

    private fun parseRawText(raw: String?): Pair<String, Boolean>? {
        if (raw.isNullOrEmpty()) return null
        val formatting = raw.contains('\n') || raw.contains('\r')
        if (formatting && raw.trim().isEmpty()) return null
        val normalized = normalizeWhitespace(raw, trim = false)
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
        obscene: Boolean = false,
        emptyBeat: Int? = null,
        ruby: List<LyricItem.WordsLyric.RubyAnnotation> = emptyList(),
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
            endsWithSpace = endsWithSpace,
            obscene = obscene,
            emptyBeat = emptyBeat,
            ruby = ruby,
        )
    }

    fun addSegment(raw: String?) {
        val value = normalizeWhitespace(raw, trim = true)
        if (value.isNotEmpty()) segments += value
    }

    private fun markPreviousSpace() {
        val index = words.lastIndex
        if (index < 0) return
        val previous = words[index]
        words[index] = when {
            previous.content.endsWith(' ') && previous.endsWithSpace -> previous
            previous.content.endsWith(' ') -> previous.copy(endsWithSpace = true)
            else -> previous.copy(content = "${previous.content} ", endsWithSpace = true)
        }
    }
}

private fun parseBody(
    root: Element,
    sidecars: Map<String, SidecarEntry>,
    agents: Map<String, LyricItem.Agent>,
): List<LyricItem> {
    val body = root.descendants("body").firstOrNull() ?: return emptyList()
    val result = mutableListOf<LyricItem>()
    var blockIndex = 0

    fun visit(
        element: Element,
        inheritedPart: String?,
        inheritedAgent: String?,
        block: Int?,
        inheritedStart: Long?,
        inheritedEnd: Long?,
    ) {
        when (element.name()) {
            "div" -> {
                blockIndex += 1
                val part = element.attr("itunes:song-part", "itunes:songPart", "song-part", "songPart")
                    ?: inheritedPart
                val agent = element.attr("ttm:agent", "agent") ?: inheritedAgent
                val range = element.timeRange(inheritedStart, inheritedEnd)
                element.directElements().forEach { child ->
                    visit(child, part, agent, blockIndex, range.start ?: inheritedStart, range.end ?: inheritedEnd)
                }
            }
            "p" -> {
                val lineBlock = block ?: run {
                    blockIndex += 1
                    blockIndex
                }
                parseLine(
                    element,
                    inheritedPart,
                    inheritedAgent,
                    lineBlock,
                    inheritedStart,
                    inheritedEnd,
                    sidecars,
                    agents,
                )?.let(result::add)
            }
            else -> {
                val range = element.timeRange(inheritedStart, inheritedEnd)
                element.directElements().forEach { child ->
                    visit(child, inheritedPart, inheritedAgent, block, range.start ?: inheritedStart, range.end ?: inheritedEnd)
                }
            }
        }
    }

    val bodyRange = body.timeRange()
    body.directElements().forEach {
        visit(it, null, null, null, bodyRange.start, bodyRange.end)
    }
    return result
}

private fun parseLine(
    element: Element,
    songPart: String?,
    inheritedAgent: String?,
    blockIndex: Int?,
    inheritedStart: Long?,
    inheritedEnd: Long?,
    sidecars: Map<String, SidecarEntry>,
    agents: Map<String, LyricItem.Agent>,
): LyricItem? {
    val key = element.attr("itunes:key", "key").orEmpty()
    val agentValue = element.attr("ttm:agent", "agent") ?: inheritedAgent.orEmpty()
    val lineAgents = resolveAgents(agentValue, agents)
    val lineRange = element.timeRange(inheritedStart, inheritedEnd)
    val parsed = parseContent(element, lineRange.start ?: inheritedStart, lineRange.end ?: inheritedEnd, agentValue)
    val sidecar = sidecars[key]

    val allTranslations = parsed.translations + sidecar?.translations.orEmpty()

    val inlineRomanizations = parsed.transliterations
    val sidecarRomanizations = sidecar?.transliterations.orEmpty()
    val allRomanizations = inlineRomanizations + sidecarRomanizations

    val words = applyRomanizations(parsed.words, allRomanizations)
    val accompaniment = parsed.backgrounds.mapNotNull { background ->
        parseAccompaniment(
            background,
            key,
            agentValue,
            sidecar,
            agents,
            fallbackStart = lineRange.start ?: words.firstOrNull()?.startTime,
            fallbackEnd = lineRange.end ?: words.lastOrNull()?.endTime,
        )
    }

    val childStart = listOfNotNull(
        words.firstOrNull()?.startTime,
        accompaniment.minOfOrNull { it.startTime },
    ).minOrNull()
    val start = resolveStart(lineRange.start, childStart) ?: return null
    val end = listOfNotNull(
        lineRange.end,
        words.lastOrNull()?.endTime,
        accompaniment.maxOfOrNull { it.endTime },
    ).maxOrNull() ?: start

    val primaryTranslation = allTranslations.map { it.copy(isBackground = false) }
    val primaryRomanization = inlineRomanizations.ifEmpty { sidecarRomanizations }
    val phonetic = primaryRomanization.firstOrNull()?.content
    val plainContent = parsed.text.trim()
    val lineKey = key.ifBlank { start.toString() }

    if (words.isEmpty()) {
        if (plainContent.isBlank() && accompaniment.isEmpty()) return null
        if (accompaniment.isEmpty()) {
            return LyricItem.NormalLyric(
                content = plainContent,
                translation = primaryTranslation.firstOrNull()?.content,
                time = start,
                key = lineKey,
                phonetic = phonetic,
                agent = agentValue,
                agents = lineAgents,
                translationVariants = allTranslations,
                transliterations = allRomanizations,
                songPart = songPart,
                blockIndex = blockIndex,
            )
        }
    }

    return LyricItem.WordsLyric(
        agent = agentValue,
        words = words,
        translation = primaryTranslation,
        startTime = start,
        endTime = maxOf(start, end),
        key = lineKey,
        phonetic = phonetic,
        accompaniment = accompaniment,
        agents = lineAgents,
        transliterations = allRomanizations,
        translationVariants = allTranslations,
        songPart = songPart,
        blockIndex = blockIndex,
        content = if (words.isEmpty()) plainContent else plainContent.takeIf { it.isNotBlank() },
    )
}

private fun parseAccompaniment(
    background: ParsedContent,
    parentKey: String,
    parentAgent: String,
    sidecar: SidecarEntry?,
    agents: Map<String, LyricItem.Agent>,
    fallbackStart: Long?,
    fallbackEnd: Long?,
): LyricItem.WordsLyric.AccompanimentLyric? {
    val words = background.words.ifEmpty {
        val start = background.declaredStart ?: fallbackStart
        val end = background.declaredEnd ?: fallbackEnd ?: start
        if (background.text.isBlank() || start == null || end == null) emptyList()
        else listOf(
            LyricItem.WordsLyric.WordWithTiming(
                content = background.text,
                startTime = start,
                endTime = maxOf(start, end),
            ),
        )
    }
    if (words.isEmpty()) return null

    val allTranslations = (background.translations + sidecar?.backgroundTranslations.orEmpty())
        .map { it.copy(isBackground = true) }
    val inlineRomanizations = background.transliterations
    val sidecarRomanizations = sidecar?.backgroundTransliterations.orEmpty()
    val allRomanizations = inlineRomanizations + sidecarRomanizations

    val agent = background.agent ?: parentAgent
    val start = resolveStart(background.declaredStart, words.first().startTime) ?: words.first().startTime
    val end = maxOf(background.declaredEnd ?: words.last().endTime, words.last().endTime)
    return LyricItem.WordsLyric.AccompanimentLyric(
        agent = agent,
        words = words,
        translation = allTranslations,
        startTime = start,
        endTime = maxOf(start, end),
        phonetic = allRomanizations.firstOrNull()?.content,
        agents = resolveAgents(agent, agents),
        transliterations = allRomanizations,
        translationVariants = allTranslations,
        key = parentKey.ifBlank { null },
        content = background.text.trim().takeIf { it.isNotBlank() },
    )
}

private fun parseContent(
    element: Element,
    inheritedStart: Long? = null,
    inheritedEnd: Long? = null,
    inheritedAgent: String? = null,
): ParsedContent {
    val range = element.timeRange(inheritedStart, inheritedEnd)
    val builder = ContentBuilder()
    val agent = element.attr("ttm:agent", "agent") ?: inheritedAgent
    walkChildren(
        element,
        builder,
        range.start ?: inheritedStart,
        range.end ?: inheritedEnd,
        agent,
    )
    val declaredRange = element.timeRange(inheritedStart)
    return ParsedContent(
        text = builder.fullText.toString(),
        words = builder.words.toList(),
        translations = builder.translations.toList(),
        transliterations = builder.transliterations.toList(),
        backgrounds = builder.backgrounds.toList(),
        segments = builder.segments.toList(),
        declaredStart = declaredRange.start,
        declaredEnd = declaredRange.end,
        agent = agent,
    )
}

private fun walkChildren(
    parent: Element,
    builder: ContentBuilder,
    inheritedStart: Long?,
    inheritedEnd: Long?,
    inheritedAgent: String?,
) {
    val children = parent.childNodes
    for (index in 0 until children.length) {
        val child = children.item(index)
        if (child is Element) walkElement(child, builder, inheritedStart, inheritedEnd, inheritedAgent)
        else if (child.nodeType == Node.TEXT_NODE) builder.appendText(child.nodeValue)
    }
}

private fun walkElement(
    element: Element,
    builder: ContentBuilder,
    inheritedStart: Long?,
    inheritedEnd: Long?,
    inheritedAgent: String?,
) {
    when (element.attr("ttm:role", "role")) {
        "x-bg" -> builder.backgrounds += parseContent(
            element,
            inheritedStart,
            inheritedEnd,
            inheritedAgent,
        ).cleanBackground()
        "x-translation" ->
            inlineTranslation(element, inheritedStart, inheritedEnd, inheritedAgent)?.let { builder.translations += it }
        "x-roman" ->
            inlineTranslation(element, inheritedStart, inheritedEnd, inheritedAgent)?.let { builder.transliterations += it }
        else -> {
            if (element.attr("tts:ruby", "ruby") == "container") {
                parseRuby(element, builder, inheritedStart, inheritedEnd)
                return
            }

            val range = element.timeRange(inheritedStart, inheritedEnd)
            val childElements = element.directElements()
            if (childElements.isEmpty()) {
                if (range.start != null && range.end != null) {
                    addTimedElement(builder, element, range.start, range.end)
                } else {
                    builder.addSegment(element.textContent)
                    builder.appendText(element.textContent)
                }
            } else {
                val beforeWords = builder.words.size
                walkChildren(
                    element,
                    builder,
                    range.start ?: inheritedStart,
                    range.end ?: inheritedEnd,
                    element.attr("ttm:agent", "agent") ?: inheritedAgent,
                )
                if (
                    builder.words.size == beforeWords &&
                    range.start != null &&
                    range.end != null &&
                    element.textContent.orEmpty().isNotBlank()
                ) {
                    addTimedElement(builder, element, range.start, range.end)
                }
            }
        }
    }
}

private fun inlineTranslation(
    element: Element,
    inheritedStart: Long?,
    inheritedEnd: Long?,
    inheritedAgent: String?,
): LyricItem.WordsLyric.Translation? {
    val parsed = parseContent(element, inheritedStart, inheritedEnd, inheritedAgent)
    if (parsed.text.isBlank() && parsed.words.isEmpty()) return null
    return LyricItem.WordsLyric.Translation(
        content = parsed.text.trim(),
        lang = element.attr("xml:lang", "lang") ?: "unknown",
        words = parsed.words,
        type = element.attr("type"),
        segments = parsed.segments,
    )
}

private fun addTimedElement(
    builder: ContentBuilder,
    element: Element,
    start: Long,
    end: Long,
    raw: String? = element.textContent,
    ruby: List<LyricItem.WordsLyric.RubyAnnotation> = emptyList(),
) {
    builder.addTimedWord(
        raw = raw,
        start = start,
        end = end,
        obscene = isTrue(element.attr("amll:obscene", "obscene")),
        emptyBeat = element.attr("amll:empty-beat", "empty-beat")?.toIntOrNull(),
        ruby = ruby,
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
                LyricItem.WordsLyric.RubyAnnotation(
                    text = normalizeWhitespace(rubyText.textContent, trim = true),
                    startTime = start,
                    endTime = maxOf(start, end),
                )
            }
        }
        .orEmpty()

    val declaredRange = element.timeRange(inheritedStart)
    val rubyStart = rubyAnnotations.minOfOrNull { it.startTime }
    val rubyEnd = rubyAnnotations.maxOfOrNull { it.endTime }
    val start = resolveStart(declaredRange.start, rubyStart)
    val end = listOfNotNull(declaredRange.end, rubyEnd)
        .maxOrNull()
        ?: inheritedEnd
    if (start != null && end != null) {
        addTimedElement(builder, element, start, end, raw = baseText, ruby = rubyAnnotations)
    } else {
        builder.appendText(baseText)
    }
}

private fun ParsedContent.cleanBackground(): ParsedContent {
    val cleanOuter = { value: String ->
        value
            .replace(BACKGROUND_OPEN, "")
            .replace(BACKGROUND_CLOSE, "")
    }
    val cleanedWords = words.mapIndexedNotNull { index, word ->
        var content = word.content
        if (index == 0) content = content.replace(BACKGROUND_OPEN, "")
        if (index == words.lastIndex) content = content.replace(BACKGROUND_CLOSE, "")
        val hadTrailingSpace = content.lastOrNull()?.isWhitespace() == true || word.endsWithSpace
        val normalized = content.trim()
        if (normalized.isBlank()) return@mapIndexedNotNull null
        word.copy(
            content = normalized + if (hadTrailingSpace && index != words.lastIndex) " " else "",
            endsWithSpace = hadTrailingSpace && index != words.lastIndex,
        )
    }
    return copy(
        text = cleanOuter(text).trim(),
        words = cleanedWords,
    )
}

private fun applyRomanizations(
    words: List<LyricItem.WordsLyric.WordWithTiming>,
    romanizations: List<LyricItem.WordsLyric.Translation>,
): List<LyricItem.WordsLyric.WordWithTiming> {
    val source = romanizations.firstOrNull { it.words.size == words.size && it.words.isNotEmpty() }
        ?: romanizations.firstOrNull { it.segments.size == words.size }
        ?: return words
    val phonetics = if (source.words.size == words.size) source.words.map { it.content.trim() } else source.segments
    return words.mapIndexed { index, word ->
        word.copy(phonetic = phonetics.getOrNull(index)?.takeIf(String::isNotBlank))
    }
}

private fun resolveAgents(value: String, definitions: Map<String, LyricItem.Agent>): List<LyricItem.Agent> =
    value.trim()
        .split(AGENT_SEPARATOR)
        .filter(String::isNotBlank)
        .distinct()
        .mapIndexed { index, id -> definitions[id] ?: LyricItem.Agent(id = id, order = definitions.size + index) }

private fun normalizeWhitespace(value: String?, trim: Boolean): String {
    if (value.isNullOrEmpty()) return ""
    val normalized = value.replace(WHITESPACE, " ")
    return if (trim) normalized.trim() else normalized
}
