package com.wonderlandkid.biliaudio.data.repository

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.AlbumImportRequest
import com.wonderlandkid.biliaudio.data.model.AlbumWithTracks
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import com.wonderlandkid.biliaudio.data.model.SegmentSpec
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.BiliVideoSearchItem
import com.wonderlandkid.biliaudio.data.model.HomeStatsMode
import com.wonderlandkid.biliaudio.data.model.ImportResult
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 专辑 / 曲目库（Room 持久化）。 */
interface AlbumRepository {
    val albums: Flow<List<Album>>
    val songs: Flow<List<TrackWithAlbum>>
    val recentAlbums: Flow<List<Album>>

    fun albumWithTracks(albumId: Long): Flow<AlbumWithTracks?>

    suspend fun getAlbum(albumId: Long): Album?
    /** 跨设备稳定键：source + bvid + page。 */
    suspend fun getAlbumBySourceKey(source: String, bvid: String, page: Int): Album?
    suspend fun getTracks(albumId: Long): List<Track>
    suspend fun trackOrders(albumIds: Set<Long>): Map<Long, List<String>>
    suspend fun getTrack(trackId: Long): Track?

    suspend fun saveAlbumWithTracks(album: Album, tracks: List<Track>): Long
    suspend fun updateAlbum(album: Album)
    suspend fun updateAlbumInfo(albumId: Long, title: String, artist: String): Boolean
    suspend fun replaceTracks(albumId: Long, tracks: List<Track>)
    suspend fun deleteAlbum(albumId: Long)

    /**
     * 更新专辑自定义封面：`coverLocalPath = null` 表示恢复 B 站原始封面。
     * @return 是否更新成功（专辑存在）
     */
    suspend fun updateAlbumCover(albumId: Long, coverLocalPath: String?): Boolean

    /** 记录播放（最近播放排序、播放次数）。 */
    suspend fun markPlayed(albumId: Long, trackId: Long)

    fun searchSongs(query: String): Flow<List<TrackWithAlbum>>
    fun searchAlbums(query: String): Flow<List<Album>>

    /** 单个专辑导入（BV 号/链接 + 可选自定义分割点）。 */
    suspend fun importAlbum(request: AlbumImportRequest): ImportResult
}

data class CoverCandidate(val title: String, val artist: String, val thumbnailUrl: String, val imageUrl: String)

/** 专辑封面搜索、下载与保存。 */
interface AlbumCoverRepository {
    suspend fun searchCovers(query: String): List<CoverCandidate>

    /** 下载远程封面图片字节（用于导出 B 站原始封面等）；失败返回 null。 */
    suspend fun fetchCoverBytes(url: String): ByteArray?

    /**
     * 保存专辑封面（把图片解码、缩放并压缩为 JPEG 存到应用私有目录）。
     * @return 保存后的本地绝对路径；图片无效返回 null
     */
    suspend fun saveAlbumCover(albumId: Long, bytes: ByteArray): String?

    /** 删除本地封面文件（不修改数据库字段）。 */
    fun deleteAlbumCoverFile(path: String?)
}

/** 文件写好后再提交路径。只在确定写库失败时清理新文件。 */
internal suspend fun AlbumCoverRepository.replaceCover(
    albums: AlbumRepository,
    albumId: Long,
    bytes: ByteArray?,
): Boolean = withContext(Dispatchers.IO) {
    val path = if (bytes == null) null else saveAlbumCover(albumId, bytes) ?: return@withContext false
    // 防止 Room 已提交、返回时收到取消，误删刚生效的文件。
    withContext(NonCancellable) {
        try {
            check(albums.updateAlbumCover(albumId, path)) { "专辑已移除" }
        } catch (e: Exception) {
            if (path != null) deleteAlbumCoverFile(path)
            throw e
        }
    }
    true
}

/** B 站视频信息 / 搜索。 */
interface BiliRepository {
    suspend fun previewVideo(bvidOrUrl: String): BiliVideoInfo

    suspend fun previewChapters(info: BiliVideoInfo): List<SegmentSpec> = emptyList()
    suspend fun searchVideos(keyword: String, page: Int = 1): List<BiliVideoSearchItem>
}

sealed interface AuthState {
    data object Unknown : AuthState
    data object LoggedOut : AuthState
    data class LoggedIn(val profile: UserProfile) : AuthState
}

enum class QrPhase { IDLE, LOADING, WAITING, SCANNED, EXPIRED, ERROR, SUCCESS }

data class QrLoginState(
    val phase: QrPhase = QrPhase.IDLE,
    /** 用于生成二维码图片的 URL */
    val qrUrl: String? = null,
    val message: String? = null,
)

/** B 站账号登录（扫码）。 */
interface AuthRepository {
    val authState: StateFlow<AuthState>
    val qrState: StateFlow<QrLoginState>
    val currentProfile: UserProfile?

    suspend fun refresh()
    suspend fun startQrLogin()
    suspend fun cancelQrLogin()
    suspend fun logout()

    /** OkHttp 请求用：`SESSDATA=..; bili_jct=..; DedeUserID=..`；未登录返回空串。 */
    fun cookieHeader(): String

    /** 未登录时也需要的 buvid 等基础 Cookie。 */
    fun baseCookieHeader(): String
}

interface SettingsRepository {
    val settings: StateFlow<AppSettings>
    suspend fun setCacheQuality(quality: CacheQuality)
    suspend fun setAudioQuality(preference: AudioQualityPreference)
    suspend fun setDarkTheme(dark: Boolean?)

    /** 维测日志开关：关闭后不再记录/打印诊断日志。 */
    suspend fun setDiagnosticLogsEnabled(enabled: Boolean)

    /** 发现页听歌统计预览口径。 */
    suspend fun setHomeStatsMode(mode: HomeStatsMode)

    /**
     * 桌面歌词总开关（设备本地，不进入归档/备份）。
     * 重新开启时同时清除锁定，设置页与媒体卡片共用这一转换。
     */
    suspend fun setDesktopLyricsEnabled(enabled: Boolean)

    /** 桌面歌词锁定/触摸穿透。 */
    suspend fun setDesktopLyricsLocked(locked: Boolean)

    /** 桌面歌词位置；传 null/null = 恢复默认位置。 */
    suspend fun setDesktopLyricsPosition(xFraction: Float?, yFraction: Float?)
}

data class AudioOffer(val hasHiRes: Boolean, val aacBytes: Long? = null, val hiResBytes: Long? = null)

/** 解析 B 站播放流（带缓存、按需刷新过期地址）。 */
interface MediaStreamResolver {
    /**
     * @param forceStandardQuality 为 true 时忽略全局音质偏好，只取普通 DASH/AAC（当前媒体项的
     *   一次性恢复用，避免重新选中同一 Hi-Res 音轨）。
     */
    suspend fun resolve(
        album: Album,
        forceRefresh: Boolean = false,
        forceStandardQuality: Boolean = false,
    ): ResolvedStreams

    suspend fun audioOffer(album: Album) =
        AudioOffer(resolveForHiResUpgrade(album).audioQualityId == com.wonderlandkid.biliaudio.data.model.HI_RES_AUDIO_ID)
    suspend fun resolveForHiResUpgrade(album: Album): ResolvedStreams = resolve(album, forceRefresh = true)
    fun invalidate(albumId: Long)
}
