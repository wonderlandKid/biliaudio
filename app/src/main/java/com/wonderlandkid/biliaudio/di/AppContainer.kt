package com.wonderlandkid.biliaudio.di

import com.wonderlandkid.biliaudio.player.highlight
import com.wonderlandkid.biliaudio.player.highlights
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

import android.content.Context
import com.wonderlandkid.biliaudio.data.impl.LocalAlbumImporterImpl
import com.wonderlandkid.biliaudio.data.repository.LocalAlbumImporter
import com.wonderlandkid.biliaudio.data.db.AppDatabase
import com.wonderlandkid.biliaudio.data.impl.AlbumCoverRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.AlbumRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.AudioCacheRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.AuthRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.BiliRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.LibraryArchiveRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.LyricsRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.LyricsSourcePreferencesImpl
import com.wonderlandkid.biliaudio.data.impl.MediaStreamResolverImpl
import com.wonderlandkid.biliaudio.data.impl.PlaybackStatsRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.PlaylistRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.SettingsRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.UserDataBackupRepositoryImpl
import com.wonderlandkid.biliaudio.data.lyrics.LyricsSourcePreferences
import com.wonderlandkid.biliaudio.data.net.BiliApi
import com.wonderlandkid.biliaudio.data.net.CookieStore
import com.wonderlandkid.biliaudio.data.net.LyricsApiClient
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.AuthRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.LibraryArchiveRepository
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.data.repository.PlaybackStatsRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.data.repository.UserDataBackupRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackEngine
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsAppearancePreferences
import com.wonderlandkid.biliaudio.player.lyrics.CurrentLyricsSession
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 应用级依赖容器（手写 DI，避免额外框架）。
 *
 * 装配顺序有依赖关系：
 * CookieStore → BiliApi → 各 Repository → MediaStreamResolver → PlaybackEngine（懒加载）。
 * 登录态变化（登录/退出/Cookie 失效）时清空媒体流 URL 缓存，避免继续用旧 Cookie 拿到的流。
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepository: SettingsRepository = SettingsRepositoryImpl(appContext)

    init {
        // 在构造会写启动日志的仓库（如 AuthRepositoryImpl）前应用持久化日志开关。
        Diag.enabled = settingsRepository.settings.value.diagnosticLogsEnabled
    }

    // ---------------- 网络 / 数据层 ----------------

    val cookieStore: CookieStore = CookieStore(appContext)

    private val biliApi: BiliApi = BiliApi(cookieStore)

    internal val desktopLyricsAppearance = DesktopLyricsAppearancePreferences(appContext)

    val biliRepository: BiliRepository = BiliRepositoryImpl(biliApi)

    private val streamResolverImpl: MediaStreamResolverImpl = MediaStreamResolverImpl(
        biliApi = biliApi,
        settingsRepository = settingsRepository,
    )

    val streamResolver: MediaStreamResolver = streamResolverImpl

    /** 专辑音频离线缓存（设备本地，不进入归档）。 */
    val audioCacheRepository: AudioCacheRepository = AudioCacheRepositoryImpl(
        context = appContext,
        streamResolver = streamResolver,
    )

    private val albumRepositoryImpl = AlbumRepositoryImpl(
        database = AppDatabase.getInstance(appContext),
        biliRepository = biliRepository,
    )

    val albumRepository: AlbumRepository = albumRepositoryImpl
    internal val cacheUpgrade = com.wonderlandkid.biliaudio.ui.settings.CacheUpgrade(
        appContext, appScope, audioCacheRepository, albumRepository, streamResolver,
    )

    /** 用户自建歌单。 */
    internal val seekVisualization by lazy {
        com.wonderlandkid.biliaudio.player.spectrum.SeekVisualization(appContext, albumRepository, audioCacheRepository)
    }

    val playlistRepository: PlaylistRepository = PlaylistRepositoryImpl(
        database = AppDatabase.getInstance(appContext),
        albumRepository = albumRepository,
    )

    /** 听歌统计（播放次数/收听时长）。 */
    val playbackStatsRepository: PlaybackStatsRepository = PlaybackStatsRepositoryImpl(
        database = AppDatabase.getInstance(appContext),
    )

    /** 歌词（在线搜索 + 本机 Room 缓存），解析见 data/lyrics/LyricsParser。 */
    val lyricsRepository: LyricsRepository = LyricsRepositoryImpl(
        database = AppDatabase.getInstance(appContext),
        api = LyricsApiClient(),
    )

    /** 每曲「优先在线」偏好（设备本地，沿用 lyrics_source）。 */
    private val lyricsSourcePreferences: LyricsSourcePreferences = LyricsSourcePreferencesImpl(appContext)

    /** 歌单 + 听歌统计的独立用户数据备份（与音乐库归档分离）。 */
    val userDataBackupRepository: UserDataBackupRepository = UserDataBackupRepositoryImpl(
        database = AppDatabase.getInstance(appContext),
        albumRepository = albumRepository,
    )

    /** 封面下载 + 自定义封面文件存取。 */
    val albumCoverRepository: AlbumCoverRepository = AlbumCoverRepositoryImpl(appContext)

    val localAlbumImporter: LocalAlbumImporter = LocalAlbumImporterImpl(appContext, albumRepository, albumCoverRepository, lyricsRepository)

    val authRepository: AuthRepository = AuthRepositoryImpl(
        context = appContext,
        api = biliApi,
        cookieStore = cookieStore,
        scope = appScope,
        onSessionChanged = { streamResolverImpl.invalidateAll() },
    )

    /** 音乐库归档（导出备份 / 导入恢复），见 docs/LIBRARY_ARCHIVE.md */
    val libraryArchiveRepository: LibraryArchiveRepository = LibraryArchiveRepositoryImpl(
        backupDir = appContext.filesDir.resolve("backups"),
        albumRepository = albumRepository,
        biliRepository = biliRepository,
        settingsRepository = settingsRepository,
        albumCoverRepository = albumCoverRepository,
        commitAlbums = albumRepositoryImpl::commitArchive,
    )

    // ---------------- 播放层 ----------------

    internal val normalization by lazy {
        com.wonderlandkid.biliaudio.player.loudness.Normalization(appContext, appScope, albumRepository, seekVisualization)
    }

    /** 进程内唯一播放引擎（持有 ExoPlayer），懒加载避免启动即初始化音频栈。 */
    internal val playbackEngine: PlaybackEngine by lazy {
        PlaybackEngine(
            playlistRepository = playlistRepository,
            context = appContext,
            scope = appScope,
            albumRepository = albumRepository,
            streamResolver = streamResolver,
            audioCacheRepository = audioCacheRepository,
            statsRepository = playbackStatsRepository,
            normalization = normalization,
            preferOnlinePlayback = { com.wonderlandkid.biliaudio.player.PlaybackSourcePreference.isOnlineFirst(appContext) },
        )
    }

    val playbackController: PlaybackController
        get() = playbackEngine

    internal val playbackHighlight by lazy {
        val state = playbackController.state
        state.highlights().stateIn(appScope, SharingStarted.Eagerly, state.value.highlight())
    }

    /**
     * 当前曲歌词的唯一读取方（页面与桌面歌词共享）。
     * 懒创建，只有消费者 acquire 后才跟踪播放/发起加载。
     */
    val currentLyrics: CurrentLyricsSession by lazy {
        CurrentLyricsSession(
            scope = appScope,
            playbackController = playbackController,
            lyricsRepository = lyricsRepository,
            sourcePreferences = lyricsSourcePreferences,
        )
    }

    /** 应用启动时触发一次登录态校验（不阻塞启动）。 */
    fun warmUp() {
        normalization
        appScope.launch {
            runCatching { authRepository.refresh() }
        }
    }
}
