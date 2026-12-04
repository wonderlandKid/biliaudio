package com.wonderlandkid.biliaudio.data.repository

import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow

/**
 * 歌词数据（在线搜索 + 本机缓存），移植自 SPICaMusic_Android 的歌词方案。
 *
 * - 在线歌词：按歌名/歌手调用歌词 API（参考项目同款接口），返回多来源候选；
 * - 本机缓存：按曲目稳定 uid（[com.wonderlandkid.biliaudio.data.model.Track.uid]）存 Room，
 *   离线可用；歌词属于设备缓存，不进入音乐库归档/用户数据备份；
 * - 原始文本解析（LRC/YRC/AMLL-TTML/纯文本）由 `data/lyrics/LyricsParser` 负责，本接口只存取原文。
 */
data class LocalLyricsEntry(val trackUid: String, val sourceName: String)

data class LocalLyricsImport(val trackUid: String, val rawLyrics: String, val sourceName: String)

interface LyricsRepository {
    val localLyrics: Flow<List<LocalLyricsEntry>>
    val localLyricsUpdates: SharedFlow<String>

    /** 整批保存本地歌词，保留每首已有的偏移。 */
    suspend fun importLocal(entries: List<LocalLyricsImport>)

    /** 仅移除当前仍为本地文件的快照。 */
    suspend fun removeLocal(trackUid: String)

    suspend fun removeLocalBatch(trackUids: Set<String>) {
        trackUids.forEach { removeLocal(it) }
    }


    /**
     * 在线搜索歌词候选。
     *
     * 网络失败、接口异常或无结果时返回空列表（不抛异常，UI 显示「暂无歌词/重试」）。
     */
    suspend fun searchOnline(title: String, artist: String = ""): List<OnlineLyricCandidate>

    /** 按曲名和专辑补查有时间轴的歌词；传空专辑时按曲名补查现场版。 */
    suspend fun searchLrclib(title: String, album: String, live: Boolean): List<OnlineLyricCandidate>

    /** 读取该曲目的歌词快照；null = 尚未缓存/从未选择。 */
    suspend fun getStored(trackUid: String): StoredLyrics?

    /**
     * 保存歌词快照。
     *
     * 自动匹配结果（[isManual] = false）不会覆盖用户手动选择/关闭的歌词状态；
     * 手动选择会清掉 [StoredLyrics.suppressed]，在线候选遇到本地原文时保留并返回本地快照。
     */
    suspend fun save(
        trackUid: String,
        rawLyrics: String,
        sourceType: LyricSourceType,
        sourceName: String,
        delayMs: Long = 0L,
        isManual: Boolean,
    ): StoredLyrics

    /** 更新歌词时间偏移（毫秒，正数 = 歌词提前）。曲目无快照时忽略。 */
    suspend fun updateDelay(trackUid: String, delayMs: Long)

    /** 关闭该曲目歌词（保留快照与偏移，UI 显示「已关闭歌词」）。 */
    suspend fun suppress(trackUid: String)

    /** 恢复歌词。保留本地原文，其他曲目清除快照后重新自动匹配。 */
    suspend fun restore(trackUid: String)
}
