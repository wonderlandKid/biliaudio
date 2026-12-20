package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent

/**
 * 当前行主文本（原文）。播放页和桌面歌词共用，避免两处对逐字行取词方式不一致。
 */
internal fun LyricItem.lyricMainText(): String = when (this) {
    is LyricItem.NormalLyric -> content
    is LyricItem.WordsLyric -> getSentenceContent()
}

/**
 * 当前行优先译文：优先中文（zh/cmn/yue 等语种标注），否则取第一个可用译文。
 *
 * AMLL-TTML 可能同时带多语种译文；LRC/YRC 只有一条 `translation`。
 * 空白译文按缺失处理，调用方据此收起译文排版。
 */
internal fun LyricItem.preferredTranslation(): String? {
    val variants = when (this) {
        is LyricItem.NormalLyric -> translationVariants
        is LyricItem.WordsLyric -> translationVariants
    }.map { TranslationCandidate(it.content, it.lang) }
    val legacy = when (this) {
        is LyricItem.NormalLyric -> listOfNotNull(translation?.let { TranslationCandidate(it, "unknown") })
        is LyricItem.WordsLyric -> translation.map { TranslationCandidate(it.content, it.lang) }
    }
    val usable = (variants + legacy).mapNotNull { candidate ->
        candidate.content.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { TranslationCandidate(it, candidate.lang) }
    }
    if (usable.isEmpty()) return null
    // 必须先按语种挑中文，再做文本选择：同一句若先以无标注出现、后以中文标注出现，
    // 提前按文本去重会把中文标注丢掉，只剩其他语言候选。
    usable.firstOrNull { isChineseLanguage(it.lang) }?.let { return it.content }
    return usable.first().content
}

private data class TranslationCandidate(val content: String, val lang: String)

private fun isChineseLanguage(lang: String): Boolean {
    val normalized = lang.trim().lowercase().replace('_', '-')
    return normalized.startsWith("zh") ||
        normalized.startsWith("cmn") ||
        normalized.startsWith("yue") ||
        normalized == "chi" ||
        normalized == "zho" ||
        normalized == "cn" ||
        normalized == "chinese" ||
        normalized == "中文"
}
