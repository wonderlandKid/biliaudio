package com.wonderlandkid.biliaudio.data.net

import com.wonderlandkid.biliaudio.data.model.HI_RES_AUDIO_ID
import com.wonderlandkid.biliaudio.data.repository.AudioOffer
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference

/**
 * DASH 音频流选择（纯函数，便于单测）。
 *
 * 音质 id（docs/API_NOTES.md §3）：30280=192K、30232=132K、30216=64K；
 * 30251 仅在 Hi-Res 优先模式下使用。
 */
object StreamSelector {
    const val HI_RES_ID = HI_RES_AUDIO_ID

    data class AudioChoice(
        val url: String,
        val qualityId: Int,
        val label: String,
        /** 接口声明的 codecs / mimeType，仅用于诊断日志（可能为空）。 */
        val codecs: String = "",
        val mimeType: String? = null,
        /** 同一音轨的备用 CDN 地址；缓存下载前用它和前几条一起测速。 */
        val alternateUrls: List<String> = emptyList(),
        val bandwidth: Long = 0,
    )

    /** 音质 id → 展示文案。 */
    fun qualityLabel(qualityId: Int): String = when (qualityId) {
        30280 -> "192K"
        30232 -> "132K"
        30216 -> "64K"
        30250 -> "杜比全景声"
        HI_RES_ID -> "Hi-Res 无损"
        else -> "音质 $qualityId"
    }

    /** 探测和下载必须按相同规则检查主地址和备选地址。 */
    internal fun selectEnhanced(dash: Dash) =
        selectAudio(listOfNotNull(dash.flac?.audio) + dash.audio, AudioQualityPreference.HI_RES)

    internal fun offer(dash: Dash): AudioOffer? {
        val enhanced = selectEnhanced(dash) ?: return null
        val hiRes = enhanced.takeIf { it.qualityId == HI_RES_ID }
        val aac = selectAudio(dash.audio, AudioQualityPreference.AUTO)
        fun bytes(choice: AudioChoice?) = choice?.bandwidth?.takeIf { it > 0 && dash.duration > 0 }
            ?.let { it * dash.duration / 8 }
        return AudioOffer(hiRes != null, bytes(aac), bytes(hiRes))
    }

    /** 按偏好选择音频流；返回 null 表示没有可用音频。 */
    fun selectAudio(
        audios: List<DashMedia>,
        preference: AudioQualityPreference,
    ): AudioChoice? {
        val candidates = audios.mapNotNull { media ->
            if (media.id == 30250 || (media.id == HI_RES_ID && preference != AudioQualityPreference.HI_RES)) {
                return@mapNotNull null
            }
            val url = media.url ?: media.backupUrls.firstOrNull() ?: return@mapNotNull null
            AudioChoice(
                url = url,
                qualityId = media.id,
                bandwidth = media.bandwidth,
                label = qualityLabel(media.id),
                codecs = media.codecs,
                mimeType = media.mimeType,
                alternateUrls = media.backupUrls.filterNot { it == url },
            )
        }
        if (candidates.isEmpty()) return null
        // 按偏好从高到低尝试；AUTO 取最高可用
        val preferredOrder = when (preference) {
            AudioQualityPreference.HI_RES -> listOf(HI_RES_ID, 30280, 30232, 30216)
            AudioQualityPreference.AUTO, AudioQualityPreference.HIGH -> listOf(30280, 30232, 30216)
            AudioQualityPreference.MEDIUM -> listOf(30232, 30216)
            AudioQualityPreference.LOW -> listOf(30216)
        }
        preferredOrder.forEach { qualityId ->
            candidates.firstOrNull { it.qualityId == qualityId }?.let { return it }
        }
        // 全是未知 id（接口变更）：AUTO/HIGH 取已知音质里最高的，其余取任意一路兜底
        return candidates.maxByOrNull { audioQualityRank(it.qualityId) }
    }

    private fun audioQualityRank(qualityId: Int): Int = when (qualityId) {
        30280 -> 3
        30232 -> 2
        30216 -> 1
        else -> 0
    }
}
