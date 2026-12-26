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
        is LyricItem.WordsLyric -> translation
    }
    // 同文不同语种标注可能分开出现，不能预先按文本去重。
    var first: String? = null
    for (variant in variants) {
        val text = variant.content.trim()
        if (text.isEmpty()) continue
        if (isChineseLanguage(variant.lang)) return text
        if (first == null) first = text
    }
    return first ?: (this as? LyricItem.NormalLyric)?.translation?.trim()?.takeIf { it.isNotEmpty() }
}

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
