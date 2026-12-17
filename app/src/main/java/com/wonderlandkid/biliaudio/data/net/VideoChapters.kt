package com.wonderlandkid.biliaudio.data.net

import com.wonderlandkid.biliaudio.data.model.SegmentSpec
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ChapterResponse(val code: Int, val data: ChapterData? = null)

@Serializable
internal data class ChapterData(@SerialName("view_points") val points: List<ChapterPoint>? = null)

@Serializable
internal data class ChapterPoint(val type: Int, val from: Long, val content: String)

private val trackNumber = Regex("""^0*(\d{1,3})\s*[.、)）]\s*""")

internal fun ChapterResponse.segments(durationMs: Long): List<SegmentSpec> {
    if (code != 0) return emptyList()
    val chapters = data?.points.orEmpty().filter { it.type == 2 }.sortedBy { it.from }
    if (chapters.size < 2) return emptyList()
    val titles = chapters.map { it.content.replace('\n', ' ').replace('\r', ' ').trim() }
    // 只剥离整组连续编号，避免误删歌名中的数字。
    val numbered = titles.withIndex().all { (index, title) ->
        trackNumber.find(title)?.groupValues?.get(1)?.toIntOrNull() == index + 1
    }
    return chapters.mapIndexed { index, point ->
        val title = if (numbered) titles[index].replaceFirst(trackNumber, "").trim() else titles[index]
        if (title.isBlank() || point.from < 0 || point.from > durationMs / 1000 ||
            point.from * 1000 >= durationMs || point.from == chapters.getOrNull(index - 1)?.from
        ) return emptyList()
        SegmentSpec(point.from * 1000, title)
    }
}
