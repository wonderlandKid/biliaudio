package com.wonderlandkid.biliaudio.player

import android.content.Context
import com.wonderlandkid.biliaudio.player.loudness.*
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import com.wonderlandkid.biliaudio.data.impl.LocalAudioIndex
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.data.repository.PlaybackStatsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import org.json.JSONException

/**
 * 单例播放引擎：唯一 ExoPlayer + 专辑分曲队列 + PlaybackState。
 * 队列语义/裁剪/进度映射/错误重试见 docs/DESIGN.md 与 docs/DECISIONS.md。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackEngine private constructor(
    context: Context,
    private val scope: CoroutineScope,
    private val albumRepository: AlbumRepository,
    private val streamResolver: MediaStreamResolver,
    private val audioCacheRepository: AudioCacheRepository,
    private val statsRepository: PlaybackStatsRepository,
    private val preferOnlinePlayback: () -> Boolean,
    private val normalization: Normalization?,
) : PlaybackController {

    companion object {
        private const val TAG = "Play"
        /** 诊断日志里最多展示的队列 id 数，避免长队列单行刷屏。 */
        private const val QUEUE_LOG_ID_LIMIT = 24

        /** 上一首：曲内进度超过该值先回到本曲开头（音乐播放器通用交互）。 */
        private const val PREVIOUS_RESTART_THRESHOLD_MS = 4_000L

        /** 进度刷新间隔。 */
        private const val PROGRESS_TICK_MS = 250L
        private const val PLAY_FADE_MS = 240L
        private const val PAUSE_FADE_MS = 180L
        private const val FADE_STEP_MS = 16L

        /** 收听时长先内存累计，每累计约 5 秒落库一次，避免每 250ms 写 DB。 */
        private const val STATS_FLUSH_MS = 5_000L

        /** 播放中保存「上次会话」的节流间隔（暂停/切歌/seek 会立即保存）。 */
        private const val SESSION_SAVE_INTERVAL_MS = 5_000L

        @Volatile
        private var instance: PlaybackEngine? = null

        /**
         * 获取（或创建）进程内唯一的播放引擎。
         *
         * AppContainer 装配建议：
         * ```
         * val playbackEngine: PlaybackEngine by lazy {
         *     PlaybackEngine.getOrCreate(appContext, appScope, albumRepository, streamResolver)
         * }
         * val playbackController: PlaybackController get() = playbackEngine
         * ```
         */
        internal fun getOrCreate(
            context: Context,
            scope: CoroutineScope,
            albumRepository: AlbumRepository,
            streamResolver: MediaStreamResolver,
            audioCacheRepository: AudioCacheRepository,
            statsRepository: PlaybackStatsRepository,
            preferOnlinePlayback: () -> Boolean = { false },
            normalization: Normalization? = null,
        ): PlaybackEngine = instance ?: synchronized(this) {
            instance ?: PlaybackEngine(
                context = context.applicationContext,
                scope = scope,
                albumRepository = albumRepository,
                streamResolver = streamResolver,
                audioCacheRepository = audioCacheRepository,
                statsRepository = statsRepository,
                preferOnlinePlayback = preferOnlinePlayback,
                normalization = normalization,
            ).also { instance = it }
        }

        /** 已创建则返回实例，供 [PlaybackService] 复用同一个 ExoPlayer。 */
        fun peek(): PlaybackEngine? = instance
    }

    private val appContext: Context = context.applicationContext

    // ---- 上次播放会话（v0.59.0：冷启动恢复队列/曲目/进度，恢复为暂停态） ----
    private val sessionStore = PlaybackSessionStore(appContext)

    /** 已恢复但尚未真正 prepare 的会话；用户播放/跳转/seek 时才解析音频流。 */
    private var pendingRestore: PendingRestore? = null

    /** 上次保存会话的时间（5 秒节流）。 */
    private var lastSessionSavedAtMs = 0L

    /** 拉流与通知栏封面加载共用的 OkHttp。 */
    internal val httpClient: OkHttpClient = MediaHttp.createClient()

    private val localAudioIndex = LocalAudioIndex(appContext)

    private class AudioSource(val album: Album, val localTrackUid: String? = null) {
        val refresh = AtomicBoolean()
        @Volatile var requested: PlaybackAudioSource? = null
        @Volatile var retrySource: PlaybackAudioSource? = null
        @Volatile var opened: PlaybackAudioSource? = null
        /** 当前来源已解析出的音轨是否为 Hi-Res FLAC（含缓存元数据）。 */
        @Volatile var openedIsFlac: Boolean = false
    }

    /**
     * 单个媒体项的音频来源覆盖：FLAC 输入缓冲恢复后，只让该媒体项改走在线普通音质，
     * 不影响同一分 P 的其他分曲；手动换源或切歌后清除。
     */
    private data class ItemAudioOverride(
        val mediaId: String,
        val forceOnline: Boolean,
        val forceStandardQuality: Boolean,
    )

    // Media3 加载线程只读已提交的队列来源；实际流地址在打开媒体时解析。
    @Volatile private var queueSources: Map<Uri, AudioSource> = emptyMap()
    @Volatile private var tickets = emptyMap<String, Ticket>()
    private var queueGeneration = 0L

    /** 每重建一次播放来源（新队列/手动换源）自增，用于拒绝延迟执行的 codec 恢复。 */
    private var sourceAttemptGeneration = 0L

    @Volatile private var itemAudioOverride: ItemAudioOverride? = null

    /** 待执行的 FLAC 输入缓冲恢复；同曲 seek、切歌或换源时取消。 */
    private var flacRecoveryJob: Job? = null
    private var flacRecoveryToken = 0L
    private var flacRecoveryExecuting = false

    private val audioDataSourceFactory: DataSource.Factory = ResolvingDataSource.Factory(
        DefaultDataSource.Factory(appContext, OkHttpDataSource.Factory(httpClient)),
        object : ResolvingDataSource.Resolver {
            override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                val source = queueSources[dataSpec.uri] ?: throw IOException("播放队列已变化")
                val ticket = tickets[dataSpec.key]
                source.localTrackUid?.let { uid ->
                    val url = try {
                        localAudioIndex.read(source.album.bvid)[uid]
                    } catch (error: JSONException) {
                        throw LocalAudioReferenceException(error)
                    } catch (error: IllegalArgumentException) {
                        throw LocalAudioReferenceException(error)
                    }
                    val uri = url?.let(Uri::parse)?.takeIf { it.scheme == "content" }
                        ?: throw LocalAudioReferenceException()
                    ticket?.open(null, online = false)
                    return dataSpec.withUri(uri)
                }
                try {
                    // toMediaItem 把 mediaId 写入 customCacheKey，Media3 会把它传给 DataSpec.key。
                    val override = itemAudioOverride?.takeIf { it.mediaId == dataSpec.key }
                    val preferred = when {
                        override?.forceOnline == true -> PlaybackAudioSource.ONLINE
                        else -> source.retrySource ?: source.requested
                            ?: if (preferOnlinePlayback()) PlaybackAudioSource.ONLINE else PlaybackAudioSource.LOCAL
                    }
                    source.opened = null
                    if (preferred == PlaybackAudioSource.LOCAL) {
                        audioCacheRepository.getCached(source.album)?.let { cached ->
                            ticket?.open(cached.audioQualityId, online = false)
                            source.opened = PlaybackAudioSource.LOCAL
                            source.openedIsFlac = cached.audioQualityId == StreamSelector.HI_RES_ID
                            return dataSpec.withUri(Uri.fromFile(File(cached.filePath)))
                        }
                    }
                    val stream = runBlocking {
                        streamResolver.resolve(
                            source.album,
                            forceRefresh = source.refresh.getAndSet(false),
                            forceStandardQuality = override?.forceStandardQuality == true,
                        )
                    }
                    if (stream.audioUrl.isBlank()) throw IOException(PlayerErrorMessages.AUDIO_STREAM_UNAVAILABLE)
                    ticket?.open(stream.audioQualityId, online = true)
                    source.opened = PlaybackAudioSource.ONLINE
                    source.openedIsFlac = stream.audioQualityId == StreamSelector.HI_RES_ID
                    return dataSpec.withUri(Uri.parse(stream.audioUrl))
                        .withAdditionalHeaders(MediaHttp.mergeHeaders(stream.headers))
                } catch (error: InterruptedException) {
                    throw InterruptedIOException("音频流请求已取消").apply { initCause(error) }
                } catch (error: Exception) {
                    throw IOException("音频流解析失败", error)
                }
            }
        },
    )

    private val mediaSourceFactory: DefaultMediaSourceFactory =
        DefaultMediaSourceFactory(appContext).setDataSourceFactory(audioDataSourceFactory)

    private val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setRenderersFactory(FlacInputBufferRenderersFactory(appContext, normalization))
        .setMediaSourceFactory(mediaSourceFactory)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            // handleAudioFocus = true：ExoPlayer 自动处理音频焦点（来电/其它 App 播放时暂停）
            true,
        )
        // 耳机拔出自动暂停
        .setHandleAudioBecomingNoisy(true)
        // 后台播放需要网络唤醒锁（MANIFEST 已声明 WAKE_LOCK）
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(5_000L)
        .setSeekForwardIncrementMs(5_000L)
        // 多 P 队列：不暂停在单个 MediaItem 末尾，由 ExoPlayer 直接预加载下一分 P
        .setPauseAtEndOfMediaItems(false)
        .build()

    /** 供 [PlaybackService] 构建 MediaSession 使用（同一个 ExoPlayer 实例）。 */
    internal val exoPlayer: ExoPlayer get() = player

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /** 与 player 媒体项一一对应的队列（用于进度换算 / 队列面板 / 重试）。 */
    private var queueEntries: List<QueueEntry> = emptyList()
    /** 当前队列是否由调用方预先洗牌；随机模式下用顺序遍历，避免 Media3 再洗一次。 */
    private var queuePreShuffled = false

    private var restoreJob: Job? = null
    private var operationJob: Job? = null
    private var progressJob: Job? = null

    /** 当前曲目是否已经因播放错误强制刷新过一次（每条曲目最多一次）。 */
    private var retriedForCurrentItem = false

    /** 当前曲目是否已经因 FLAC 输入缓冲不足切到普通音质（每条曲目最多一次）。 */
    private var recoveredFromFlacBufferForCurrentItem = false

    /** 最近一次记录“播放中”的曲目，避免同一首歌重复累加播放次数。 */
    private var lastRecordedTrackId: Long? = null

    // ---- 收听时长统计（内存累计，定期落库） ----
    private var statsTrackUid: String? = null
    private var statsAlbumId: Long? = null
    private var statsPendingMs = 0L
    private var statsLastTickMs = 0L

    // ---- 诊断计时（Diag tag = "Play"，避免噪音：每首歌切换最多 2~3 行） ----

    /** 当前曲目开始时间（切歌时重置）。 */
    private var itemStartedAtMs = 0L

    /** 当前曲目是否已记录过音频 READY。 */
    private var itemReadyLogged = false

    /** 当前曲目是否已记录过 BUFFERING（避免缓冲抖动刷屏）。 */
    private var itemBufferingLogged = false

    /** 播放器位置离散事件（seek/循环等）序号，随播放状态一起发布给歌词时钟。 */
    private var positionDiscontinuitySeq = 0L

    /** 前台播放服务是否已拉起过（避免重复日志）。 */
    private var serviceStartLogged = false

    private val trimPreferences = TrackTrim.preferences(appContext)
    private var trimGain = TrackTrim.gain(0)
    private var fadeGain = 0f
    private var fadeJob: Job? = null
    private var pauseRequested = false
    override fun setTrackTrim(uid: String, level: Int) {
        val entry = queueEntries.getOrNull(player.currentMediaItemIndex) ?: return
        if (statsUidOf(entry) != uid) return
        val selected = level.coerceIn(-TrackTrim.MaxLevel, TrackTrim.MaxLevel)
        applyTrimLevel(selected)
        if (trimPreferences.getInt(uid, 0) != selected) {
            trimPreferences.edit().putInt(uid, selected).apply()
        }
    }

    override suspend fun setLibraryTrackTrim(level: Int): Int {
        val keys = withContext(Dispatchers.IO) {
            combine(albumRepository.albums, albumRepository.songs, TrackTrim::libraryKeys).first()
        }
        if (keys.isEmpty()) return 0

        val selected = level.coerceIn(-TrackTrim.MaxLevel, TrackTrim.MaxLevel)
        val editor = trimPreferences.edit()
        for (key in keys) {
            if (selected == 0) editor.remove(key) else editor.putInt(key, selected)
        }
        editor.apply()

        tickets.values.filter { it.uid in keys }.forEach { it.trim = selected }
        if (pendingRestore == null) applyCurrentTrim()
        Diag.log(TAG, "library track trim count=${keys.size} level=$selected")
        return keys.size
    }

    override suspend fun setAlbumTrackTrim(albumId: Long, level: Int): Int {
        val albumKeys = withContext(Dispatchers.IO) {
            TrackTrim.albumKeys(albumId, albumRepository.getTracks(albumId))
        }
        val selected = level.coerceIn(-TrackTrim.MaxLevel, TrackTrim.MaxLevel)
        val current = queueEntries.getOrNull(player.currentMediaItemIndex)
        // 队列可能还是保存分割点前的条目：同时写当前有效播放键，否则 applyCurrentTrim 读不到新档位。
        val effectiveKey = current?.takeIf { it.albumId == albumId }?.let(::statsUidOf)
        val keys = TrackTrim.keysForAlbumBatch(albumKeys, effectiveKey)
        val editor = trimPreferences.edit()
        for (key in keys) {
            if (selected == 0) editor.remove(key) else editor.putInt(key, selected)
        }
        editor.apply()

        tickets.values.filter { it.uid in keys }.forEach { it.trim = selected }
        if (effectiveKey != null && pendingRestore == null) applyCurrentTrim()
        Diag.log(
            TAG,
            "album track trim album=$albumId count=${albumKeys.size} level=$selected " +
                "staleCurrentKey=${effectiveKey != null && effectiveKey !in albumKeys}",
        )
        return albumKeys.size
    }

    private fun applyCurrentTrim() {
        val entry = queueEntries.getOrNull(player.currentMediaItemIndex) ?: return
        applyTrimLevel(trimPreferences.getInt(statsUidOf(entry), 0))
    }

    private fun applyTrimLevel(level: Int) {
        player.currentMediaItem?.mediaId?.let { tickets[it]?.trim = level }
        val gain = TrackTrim.gain(level)
        if (trimGain != gain) {
            trimGain = gain
            updateVolume()
            Diag.log(TAG, "track trim index=${player.currentMediaItemIndex} level=$level gain=$gain")
        }
    }

    private fun updateVolume() {
        player.volume = if (normalization == null) trimGain * fadeGain else fadeGain
    }

    private fun fadeVolumeTo(target: Float, durationMs: Long, onComplete: () -> Unit = {}) {
        fadeJob?.cancel()
        val initial = fadeGain
        fadeJob = scope.launch {
            val start = SystemClock.elapsedRealtime()
            while (fadeGain != target) {
                val fraction = ((SystemClock.elapsedRealtime() - start).toFloat() / durationMs).coerceIn(0f, 1f)
                val eased = fraction * fraction * (3f - 2f * fraction)
                fadeGain = if (fraction == 1f) target else initial + (target - initial) * eased
                updateVolume()
                if (fraction < 1f) delay(FADE_STEP_MS)
            }
            onComplete()
        }
    }

    private fun resetFade() {
        fadeJob?.cancel()
        pauseRequested = false
        fadeGain = 0f
        updateVolume()
    }

    init {
        player.addListener(PlayerEvents())
        player.addAnalyticsListener(AudioCodecEvents())
        updateVolume()
        startProgressTicker()
        restoreLastSession()
    }

    /**
     * Media3 遇到超过解码器输入缓冲的 FLAC 样本时只跳过样本并刷新解码器，不会触发
     * onPlayerError；这里捕获该 codec 错误，做一次当前媒体项的普通音质恢复。
     */
    private inner class AudioCodecEvents : AnalyticsListener {
        override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
            // 先核对错误属于哪个媒体期，避免 Media3 异步投递的旧错误作用到刚切换的曲目。
            if (!isCurrentAudioCodecEvent(
                    eventWindowIndex = eventTime.windowIndex,
                    currentWindowIndex = eventTime.currentWindowIndex,
                    eventMediaPeriod = eventTime.mediaPeriodId,
                    currentMediaPeriod = eventTime.currentMediaPeriodId,
                )
            ) {
                Diag.log(TAG, "ignore stale audio codec error window=${eventTime.windowIndex}/${eventTime.currentWindowIndex}")
                return
            }
            onFlacCodecError(eventTime, audioCodecError)
        }
    }

    // ------------------------------------------------------------------ 对外控制

    override fun playAlbum(albumId: Long, startTrackIndex: Int) {
        launchOperation {
            Diag.log(TAG, "playAlbum album=$albumId startIndex=$startTrackIndex")
            // 重新播放时从 DB 取最新专辑（换封面后控制中心 artwork 要跟着变）
            val album = requireAlbum(albumId)
            val entries = albumQueue(album)
            startQueue(
                entries = entries,
                albums = mapOf(albumId to album),
                startIndex = startTrackIndex.coerceIn(0, entries.lastIndex),
                startPositionMs = 0L,
            )
        }
    }

    private suspend fun albumQueue(album: Album): List<QueueEntry> {
        val tracks = albumRepository.getTracks(album.id).ifEmpty { listOf(wholeAlbumTrack(album)) }
        return PlaybackMapping.buildQueueEntries(album, tracks)
    }

    /** 未分割专辑的虚拟整张曲目（不写库，只在播放队列中使用）。 */
    private fun wholeAlbumTrack(album: Album): Track = Track(
        id = -album.id,
        uid = "album:${album.id}",
        albumId = album.id,
        index = 0,
        title = album.title,
        startMs = 0L,
        endMs = album.durationMs.coerceAtLeast(1L),
    )

    override fun playTrack(albumId: Long, trackId: Long) {
        launchOperation {
            Diag.log(TAG, "playTrack album=$albumId track=$trackId")
            val album = requireAlbum(albumId)
            val entries = albumQueue(album)
            val targetIndex = entries.indexOfFirst { it.track.id == trackId }
            require(targetIndex >= 0) { "歌曲不存在或已被删除" }
            startQueue(
                entries = entries,
                albums = mapOf(albumId to album),
                startIndex = targetIndex,
                startPositionMs = 0L,
            )
        }
    }

    override fun playSongs(songs: List<TrackWithAlbum>, startIndex: Int) =
        prepareSongs(songs, startIndex, preShuffled = false)

    override fun playShuffledSongs(songs: List<TrackWithAlbum>, startIndex: Int) =
        prepareSongs(songs, startIndex, preShuffled = true)

    override fun playPlaylist(playlistId: Long, songs: List<TrackWithAlbum>, startIndex: Int) =
        prepareSongs(songs, startIndex, false, "playlist:$playlistId")

    private fun prepareSongs(songs: List<TrackWithAlbum>, startIndex: Int, preShuffled: Boolean, contextKey: String = "other") {
        launchOperation {
            val albums = songs.associate { it.album.id to it.album }
            val command = if (preShuffled) "playShuffledSongs" else "playSongs"
            Diag.log(TAG, "$command songs=${songs.size} startIndex=$startIndex albums=${albums.size}")
            require(songs.isNotEmpty()) { "没有可播放的歌曲" }
            startQueue(
                entries = PlaybackMapping.buildQueueEntries(songs),
                albums = albums,
                startIndex = startIndex.coerceIn(0, songs.lastIndex),
                startPositionMs = 0L,
                preShuffled = preShuffled,
                contextKey = contextKey,
            )
        }
    }

    override fun togglePlayPause() {
        if (pendingRestore != null) {
            resumeRestoredSession()
            return
        }
        if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
            play()
            return
        }
        if (player.playbackState == Player.STATE_ENDED) {
            Diag.log(TAG, "cmd togglePlayPause → replay from start index=${player.currentMediaItemIndex}")
            player.seekToDefaultPosition(0)
            player.play()
            ensureServiceStarted()
            return
        }
        val goingToPlay = !player.playWhenReady || pauseRequested
        Diag.log(
            TAG,
            "cmd togglePlayPause → ${if (goingToPlay) "play" else "pause"} " +
                "index=${player.currentMediaItemIndex} pos=${player.currentPosition}ms",
        )
        if (goingToPlay) play() else pause()
    }

    override fun play() {
        if (pendingRestore != null) {
            resumeRestoredSession()
            return
        }
        if (queueEntries.isEmpty()) return
        if (pauseRequested) {
            pauseRequested = false
            fadeVolumeTo(1f, PLAY_FADE_MS)
        }
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0)
        if (player.playbackState == Player.STATE_IDLE) {
            val currentMediaId = player.currentMediaItem?.mediaId
            // 同一曲目恢复后的 AAC 覆盖要保留到切曲或显式换源，避免重播又打开已知坏 FLAC。
            val keepFlacRecovery = itemAudioOverride?.mediaId == currentMediaId
            retriedForCurrentItem = false
            if (!keepFlacRecovery) {
                recoveredFromFlacBufferForCurrentItem = false
                itemAudioOverride = null
            }
            _state.update { it.copy(error = null) }
            player.prepare()
        }
        player.play()
        ensureServiceStarted()
    }

    override fun pause() {
        if (pendingRestore != null || pauseRequested) return
        if (!player.isPlaying || fadeGain == 0f) {
            pauseImmediately()
            return
        }
        pauseRequested = true
        Diag.log(TAG, "pause fade index=${player.currentMediaItemIndex}")
        fadeVolumeTo(0f, PAUSE_FADE_MS) {
            pauseRequested = false
            player.pause()
        }
    }

    internal fun pauseImmediately() {
        resetFade()
        player.pause()
    }

    override fun next() {
        if (pendingRestore != null) {
            resumeRestoredSession { next() }
            return
        }
        invalidateFlacRecovery("next")
        Diag.log(
            TAG,
            "cmd next index=${player.currentMediaItemIndex} pos=${player.currentPosition}ms " +
                "shuffle=${player.shuffleModeEnabled} repeat=${player.repeatMode}",
        )
        if (player.mediaItemCount == 0) return
        val needsPrepare = player.playbackState == Player.STATE_IDLE
        if (player.shuffleModeEnabled) {
            // 随机模式交给播放器按随机顺序前进（会遵循循环模式）
            player.seekToNext()
            if (needsPrepare) play()
            return
        }
        val currentIndex = player.currentMediaItemIndex
        val nextIndex = when {
            currentIndex < player.mediaItemCount - 1 -> currentIndex + 1
            player.repeatMode == Player.REPEAT_MODE_ALL -> 0
            else -> C.INDEX_UNSET
        }
        if (nextIndex != C.INDEX_UNSET) {
            player.seekToDefaultPosition(nextIndex)
        } else {
            // 已是队列末尾：回到本曲开头
            player.seekTo(0)
        }
        if (needsPrepare) play()
    }

    override fun previous() {
        if (pendingRestore != null) {
            resumeRestoredSession { previous() }
            return
        }
        invalidateFlacRecovery("previous")
        Diag.log(
            TAG,
            "cmd previous index=${player.currentMediaItemIndex} pos=${player.currentPosition}ms",
        )
        if (player.mediaItemCount == 0) return
        val needsPrepare = player.playbackState == Player.STATE_IDLE
        // 播放超过 4 秒时，上一首先回本曲开头（音乐播放器通用行为）
        if (player.currentPosition > PREVIOUS_RESTART_THRESHOLD_MS) {
            player.seekTo(0)
            if (needsPrepare) play()
            return
        }
        if (player.shuffleModeEnabled) {
            player.seekToPrevious()
            if (needsPrepare) play()
            return
        }
        val currentIndex = player.currentMediaItemIndex
        val previousIndex = when {
            currentIndex > 0 -> currentIndex - 1
            player.repeatMode == Player.REPEAT_MODE_ALL -> player.mediaItemCount - 1
            else -> C.INDEX_UNSET
        }
        if (previousIndex != C.INDEX_UNSET) {
            player.seekToDefaultPosition(previousIndex)
        } else {
            player.seekTo(0)
        }
        if (needsPrepare) play()
    }

    override fun seekToTrackPosition(positionMs: Long) {
        if (pendingRestore != null) {
            resumeRestoredSession(autoPlay = false) { seekToTrackPosition(positionMs) }
            return
        }
        invalidateFlacRecovery("seek track")
        val entry = queueEntries.getOrNull(player.currentMediaItemIndex) ?: return
        val target = positionMs.coerceIn(0L, entry.durationMs.coerceAtLeast(0L))
        Diag.log(
            TAG,
            "cmd seek index=${player.currentMediaItemIndex} target=${target}ms " +
                "from=${player.currentPosition}ms",
        )
        player.seekTo(target)
        publishProgress()
        persistSession()
    }

    override fun seekToAlbumPosition(albumPositionMs: Long) {
        if (pendingRestore != null) {
            resumeRestoredSession(autoPlay = false) { seekToAlbumPosition(albumPositionMs) }
            return
        }
        invalidateFlacRecovery("seek album")
        Diag.log(TAG, "cmd seek album position=${albumPositionMs}ms")
        val currentEntry = queueEntries.getOrNull(player.currentMediaItemIndex) ?: return
        val albumDuration = currentEntry.albumDurationMs.coerceAtLeast(currentEntry.durationMs)
        val target = PlaybackMapping.clampAlbumPosition(albumPositionMs, albumDuration)
        val localPosition = target - currentEntry.track.startMs
        if (localPosition in 0L..currentEntry.durationMs) {
            Diag.log(
                TAG,
                "cmd seek album → index=${player.currentMediaItemIndex} local=${localPosition}ms",
            )
            player.seekTo(localPosition)
        } else {
            // 目标落在本专辑别的曲目上：跳队列 + 曲内定位
            val targetIndex = PlaybackMapping.findQueueIndexAtAlbumPosition(
                entries = queueEntries,
                albumId = currentEntry.albumId,
                albumPositionMs = target,
            )
            if (targetIndex < 0) {
                Diag.log(TAG, "cmd seek album → target index not found, dropped (target=${target}ms)")
                return
            }
            val targetEntry = queueEntries[targetIndex]
            val targetLocal = (target - targetEntry.track.startMs)
                .coerceIn(0L, targetEntry.durationMs.coerceAtLeast(0L))
            Diag.log(TAG, "cmd seek album → jump index=$targetIndex local=${targetLocal}ms")
            player.seekTo(targetIndex, targetLocal)
        }
        publishProgress()
    }

    override fun jumpToQueueIndex(index: Int) {
        if (pendingRestore != null) {
            resumeRestoredSession { jumpToQueueIndex(index) }
            return
        }
        invalidateFlacRecovery("jump queue")
        Diag.log(
            TAG,
            "cmd jump queueIndex=$index size=${queueEntries.size} " +
                "track=${queueEntries.getOrNull(index)?.track?.id}",
        )
        if (index !in queueEntries.indices) return
        player.seekToDefaultPosition(index)
        play()
    }

    override fun setRepeatMode(mode: RepeatMode) {
        Diag.log(TAG, "cmd repeatMode=${mode.name}")
        player.repeatMode = mode.toPlayerRepeatMode()
    }

    override fun cycleRepeatMode() {
        setRepeatMode(_state.value.repeatMode.nextRepeatMode())
    }

    override fun toggleShuffle() {
        Diag.log(TAG, "cmd toggleShuffle → ${!player.shuffleModeEnabled}")
        player.shuffleModeEnabled = !player.shuffleModeEnabled
    }

    override fun cyclePlaybackMode() {
        Diag.log(TAG, "cmd cyclePlaybackMode from=${_state.value.playbackMode}")
        when (_state.value.playbackMode.next()) {
            PlaybackMode.SHUFFLE -> {
                player.repeatMode = Player.REPEAT_MODE_OFF
                player.shuffleModeEnabled = true
            }
            PlaybackMode.SEQUENTIAL -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_OFF
            }
            PlaybackMode.LOOP_ALL -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            PlaybackMode.LOOP_ONE -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ONE
            }
        }
    }

    override fun switchAudioSource(source: PlaybackAudioSource) {
        if (pendingRestore != null) {
            resumeRestoredSession(autoPlay = false) { switchAudioSource(source) }
            return
        }
        if (queueEntries.getOrNull(player.currentMediaItemIndex)?.isLocalAlbum == true) return
        val index = player.currentMediaItemIndex
        val shuffleOrder = player.shuffleOrder
        val audio = player.currentMediaItem?.localConfiguration?.uri?.let(queueSources::get) ?: return
        if (source == PlaybackAudioSource.LOCAL && audioCacheRepository.getCached(audio.album) == null) {
            _state.update { it.copy(error = "当前分 P 还没有本地缓存") }
            return
        }
        if (audio.opened == source && player.playbackState == Player.STATE_READY) return

        val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }
        val position = player.currentPosition
        // 淡出期间 playWhenReady 仍为 true，切源前先兑现用户的暂停请求。
        if (pauseRequested) pauseImmediately()
        val wasPlaying = player.playWhenReady
        invalidateFlacRecovery("source switch")
        audio.requested = source
        audio.retrySource = null
        audio.opened = null
        retriedForCurrentItem = false
        recoveredFromFlacBufferForCurrentItem = false
        sourceAttemptGeneration++
        itemAudioOverride = null
        Diag.log(TAG, "audio source requested index=$index source=$source")
        player.stop()
        player.setMediaItems(items, index, position)
        player.setShuffleOrder(shuffleOrder)
        player.playWhenReady = wasPlaying
        _state.update { it.copy(audioSource = null, isLoading = true, error = null) }
        player.prepare()
    }

    override fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    override fun updateQueuedAlbumInfo(albumId: Long, title: String, artist: String) {
        val previousEntries = queueEntries
        val updated = previousEntries.map { entry ->
            if (entry.albumId != albumId) entry else entry.copy(
                track = if (entry.track.id == -albumId) entry.track.copy(title = title) else entry.track,
                albumTitle = title,
                artist = artist,
            )
        }
        if (previousEntries == updated) return

        queueEntries = updated
        val restored = pendingRestore
        if (restored != null) {
            pendingRestore = restored.copy(entries = updated)
        } else {
            // URI 和裁剪区间保持一致，Media3 就地更新媒体项及其通知栏元数据。
            for (index in updated.indices) {
                val entry = updated[index]
                if (entry == previousEntries[index]) continue
                val item = player.getMediaItemAt(index)
                val metadata = item.mediaMetadata.buildUpon()
                    .setTitle(entry.track.title)
                    .setAlbumTitle(entry.albumTitle)
                    .setArtist(entry.artist)
                    .build()
                player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(metadata).build())
            }
        }
        _state.update { state ->
            state.copy(queue = updated, currentTrack = updated.getOrNull(state.currentIndex)?.track)
        }
        Diag.log(TAG, "queue album metadata updated album=$albumId pendingRestore=${restored != null}")
    }

    // ------------------------------------------------------------------ 队列准备

    /** 启动一次“准备队列”的任务（新的操作会取消上一次尚未完成的准备）。 */
    private fun launchOperation(block: suspend () -> Unit) {
        restoreJob?.cancel()
        operationJob?.cancel()
        operationJob = scope.launch {
            _state.update { it.copy(isLoading = true, error = null, audioSource = null) }
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "准备播放失败", error)
                Diag.log(
                    TAG,
                    "prepare FAILED index=${_state.value.currentIndex} " +
                        "queue=${queueEntries.size}: ${error.javaClass.simpleName}: ${error.message}",
                    error,
                )
                _state.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = player.isPlaying,
                        error = PlayerErrorMessages.forException(error),
                    )
                }
            }
        }
    }

    private suspend fun requireAlbum(albumId: Long): Album =
        albumRepository.getAlbum(albumId) ?: throw IllegalStateException("专辑不存在或已被删除")

    private fun startQueue(
        entries: List<QueueEntry>,
        albums: Map<Long, Album>,
        startIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean = true,
        preShuffled: Boolean = false,
        contextKey: String = "album:${entries.first().albumId}",
    ) {
        val generation = ++queueGeneration
        val sources = mutableMapOf<Uri, AudioSource>()
        val urls = entries.associate { entry ->
            val album = albums.getValue(entry.albumId)
            val track = entry.track
            val source = if (track.hasOwnSource) album.copy(cid = track.sourceCid, page = track.sourcePage) else album
            val localTrackUid = track.uid.takeIf { album.isLocal }
            val sourceKey = localTrackUid ?: source.cid.toString()
            val uri = Uri.parse("biliaudio://queue/$generation/${source.id}/$sourceKey")
            sources.getOrPut(uri) { AudioSource(source, localTrackUid) }
            track.uid to uri.toString()
        }
        val specs = PlaybackMapping.buildPlaySpecsForTracks(entries, urls)
        val plans = normalization?.Queue(entries.map { Song(albums.getValue(it.albumId), it.track) }, contextKey)
            ?.tickets().orEmpty()
        tickets = specs.map { it.mediaId }.zip(plans).toMap()
        val items = specs.map { spec ->
            PlaybackMapping.toMediaItem(
                spec,
                artworkData = null,
                localArtworkPath = albums[spec.albumId]?.coverLocalPath,
            ).buildUpon().setTag(tickets[spec.mediaId]).build()
        }
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        val safePosition = startPositionMs.coerceAtLeast(0L)

        flushListeningStats()
        statsTrackUid = null
        statsAlbumId = null
        statsPendingMs = 0L
        statsLastTickMs = 0L
        queueEntries = entries
        queueSources = sources
        pendingRestore = null
        invalidateFlacRecovery("queue changed")
        retriedForCurrentItem = false
        recoveredFromFlacBufferForCurrentItem = false
        sourceAttemptGeneration++
        itemAudioOverride = null
        lastRecordedTrackId = null
        itemStartedAtMs = System.currentTimeMillis()
        itemReadyLogged = false
        itemBufferingLogged = false
        resetFade()
        if (!autoPlay) player.pause()
        queuePreShuffled = preShuffled
        player.setMediaItems(items, safeIndex, safePosition)
        applyQueueShuffleOrder(items.size)
        player.prepare()
        if (autoPlay) {
            player.play()
            if (player.isPlaying && fadeGain == 0f) fadeVolumeTo(1f, PLAY_FADE_MS)
        }

        val entry = entries[safeIndex]
        _state.value = PlaybackState(
            currentTrack = entry.track,
            currentAlbumId = entry.albumId,
            queue = entries,
            currentIndex = safeIndex,
            isPlaying = player.isPlaying,
            isLoading = player.playbackState == Player.STATE_BUFFERING,
            playWhenReady = player.playWhenReady,
            positionMs = safePosition,
            trackDurationMs = entry.durationMs,
            albumPositionMs = entry.track.startMs + safePosition,
            albumDurationMs = entry.albumDurationMs,
            repeatMode = player.repeatMode.toAppRepeatMode(),
            shuffle = player.shuffleModeEnabled,
        )
        Diag.log(
            TAG,
            "startQueue album=${entry.albumId} tracks=${entries.size} startIndex=$safeIndex " +
                "startPos=${safePosition}ms albumMs=${entry.albumDurationMs} clips=${clipSummary(specs)} " +
                "preShuffled=$preShuffled ids=${queueIdSummary(entries)}",
        )
        recordPlayed(entry)
        if (autoPlay) ensureServiceStarted()
        persistSession()
    }

    /**
     * 队列替换/模式切换后重建 Media3 的随机遍历顺序：
     * 已洗牌队列用内置顺序遍历（正确处理删除区间），普通队列用新的默认随机序。
     */
    private fun applyQueueShuffleOrder(itemCount: Int) {
        if (!player.shuffleModeEnabled) return
        player.setShuffleOrder(
            if (queuePreShuffled) {
                ShuffleOrder.UnshuffledShuffleOrder(itemCount)
            } else {
                ShuffleOrder.DefaultShuffleOrder(itemCount)
            },
        )
    }

    /** 队列起始日志只带稳定 id；超长队列截断，避免诊断环形缓冲被单行占满。 */
    private fun queueIdSummary(entries: List<QueueEntry>): String =
        entries.take(QUEUE_LOG_ID_LIMIT).joinToString(",") { it.track.id.toString() } +
            if (entries.size > QUEUE_LOG_ID_LIMIT) ",…(${entries.size})" else ""

    // ------------------------------------------------------------------ 上次会话恢复

    /**
     * 冷启动恢复上次播放会话（v0.59.0）。
     *
     * 只恢复「状态」（队列/曲目/曲内进度/播放模式，暂停态）并显示在迷你条上；
     * 不在这里解析音频流，避免启动即发网络请求。用户点播放/切歌/seek 时再走
     * [resumeRestoredSession] 真正 prepare 队列。
     */
    private fun restoreLastSession() {
        val session = sessionStore.load() ?: return
        restoreJob = scope.launch {
            try {
                val album = albumRepository.getAlbum(session.albumId)
                if (album == null) {
                    Diag.log(TAG, "session restore SKIP: album missing album=${session.albumId}")
                    sessionStore.clear()
                    return@launch
                }
                val entries = albumQueue(album)
                val index = resolveRestoredIndex(entries, session)
                val entry = entries.getOrNull(index) ?: run {
                    sessionStore.clear()
                    return@launch
                }
                val duration = entry.durationMs.coerceAtLeast(0L)
                // 上次停在结尾附近时从头开始，避免一恢复就是播放结束状态。
                val position = if (duration > 0L && session.positionMs >= duration - 500L) {
                    0L
                } else {
                    session.positionMs.coerceIn(0L, duration)
                }
                queueEntries = entries
                lastRecordedTrackId = entry.track.id
                pendingRestore = PendingRestore(
                    albumId = album.id,
                    entries = entries,
                    index = index,
                    positionMs = position,
                    repeatMode = session.repeatMode,
                    shuffle = session.shuffle,
                )
                _state.value = PlaybackState(
                    currentTrack = entry.track,
                    currentAlbumId = album.id,
                    queue = entries,
                    currentIndex = index,
                    isPlaying = false,
                    isLoading = false,
                    positionMs = position,
                    trackDurationMs = entry.durationMs,
                    albumPositionMs = entry.track.startMs + position,
                    albumDurationMs = entry.albumDurationMs,
                    repeatMode = session.repeatMode,
                    shuffle = session.shuffle,
                )
                Diag.log(
                    TAG,
                    "session RESTORE album=${album.id} track=${entry.track.id} " +
                        "index=$index pos=${position}ms queue=${entries.size} " +
                        "mode=${session.repeatMode} shuffle=${session.shuffle}",
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Diag.log(
                    TAG,
                    "session restore FAILED: ${error.javaClass.simpleName}: ${error.message}",
                    error,
                )
            }
        }
    }

    /** 恢复会话里匹配曲目：优先 trackId，其次 startMs（重新分割后 id 会变），最后 index。 */
    private fun resolveRestoredIndex(entries: List<QueueEntry>, session: PlaybackSession): Int {
        entries.indexOfFirst { it.track.id == session.trackId }
            .takeIf { it >= 0 }?.let { return it }
        entries.indexOfFirst { it.track.startMs == session.trackStartMs }
            .takeIf { it >= 0 }?.let { return it }
        entries.indexOfFirst { it.track.index == session.trackIndex }
            .takeIf { it >= 0 }?.let { return it }
        return 0
    }

    /**
     * 真正 prepare 恢复出来的队列。
     *
     * @param autoPlay false 时只准备队列并定位（例如用户只是在播放页拖动进度条），保持暂停。
     * @param after 准备完成后执行的动作（next/previous/seek/jump 在恢复态下先恢复再执行）。
     */
    private fun resumeRestoredSession(autoPlay: Boolean = true, after: (() -> Unit)? = null) {
        val pending = pendingRestore
        if (pending == null) {
            after?.invoke()
            return
        }
        Diag.log(
            TAG,
            "session RESUME album=${pending.albumId} index=${pending.index} " +
                "pos=${pending.positionMs}ms autoPlay=$autoPlay",
        )
        launchOperation {
            val album = requireAlbum(pending.albumId)
            player.repeatMode = pending.repeatMode.toPlayerRepeatMode()
            player.shuffleModeEnabled = pending.shuffle
            startQueue(
                entries = (pendingRestore ?: pending).entries,
                albums = mapOf(album.id to album),
                startIndex = pending.index,
                startPositionMs = pending.positionMs,
                autoPlay = autoPlay,
            )
            after?.invoke()
        }
    }

    /** 保存当前播放会话（轻量 JSON，5 秒节流；暂停/切歌/seek/播完会立即保存）。 */
    private fun persistSession() {
        val snapshot = _state.value
        val track = snapshot.currentTrack ?: return
        val albumId = snapshot.currentAlbumId ?: return
        if (snapshot.queue.isEmpty()) return
        lastSessionSavedAtMs = SystemClock.elapsedRealtime()
        sessionStore.save(
            PlaybackSession(
                albumId = albumId,
                trackId = track.id,
                trackStartMs = track.startMs,
                trackIndex = track.index,
                positionMs = snapshot.positionMs.coerceAtLeast(0L),
                repeatMode = snapshot.repeatMode,
                shuffle = snapshot.shuffle,
                savedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    // ------------------------------------------------------------------ 状态同步

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                if (player.isPlaying) {
                    publishProgress()
                    accumulateListeningStats()
                    if (SystemClock.elapsedRealtime() - lastSessionSavedAtMs >= SESSION_SAVE_INTERVAL_MS) {
                        persistSession()
                    }
                } else {
                    flushListeningStats()
                    statsLastTickMs = 0L
                }
                delay(PROGRESS_TICK_MS)
            }
        }
    }

    /** 按真实经过时间累计当前曲目收听时长；每 5 秒落库一次。 */
    private fun accumulateListeningStats() {
        val entry = queueEntries.getOrNull(player.currentMediaItemIndex) ?: return
        val uid = statsUidOf(entry)
        val now = SystemClock.elapsedRealtime()
        val last = statsLastTickMs
        if (statsTrackUid != uid || statsAlbumId != entry.albumId) {
            flushListeningStats()
            statsTrackUid = uid
            statsAlbumId = entry.albumId
            statsPendingMs = 0L
        }
        statsLastTickMs = now
        if (last <= 0L) return
        val delta = (now - last).coerceIn(0L, PROGRESS_TICK_MS * 4)
        statsPendingMs += delta
        if (statsPendingMs >= STATS_FLUSH_MS) flushListeningStats()
    }

    /** 把内存里累计的收听时长异步落库；清空 pending。 */
    private fun flushListeningStats() {
        val uid = statsTrackUid ?: return
        val albumId = statsAlbumId ?: return
        val delta = statsPendingMs
        statsPendingMs = 0L
        if (delta <= 0L) return
        scope.launch {
            runCatching { statsRepository.addListeningTime(albumId, uid, delta) }
                .onFailure {
                    Diag.log("Stats", "addListeningTime FAILED album=$albumId delta=${delta}ms", it)
                    Log.w(TAG, "写入收听时长失败", it)
                }
        }
    }

    private fun currentAudioSource() =
        player.currentMediaItem?.localConfiguration?.uri?.let { queueSources[it]?.opened }

    private fun publishProgress() {
        val entry = queueEntries.getOrNull(player.currentMediaItemIndex) ?: return
        val position = player.currentPosition.coerceIn(0L, entry.durationMs.coerceAtLeast(0L))
        _state.update {
            it.copy(
                positionMs = position,
                trackDurationMs = entry.durationMs,
                albumPositionMs = PlaybackMapping.trackPositionToAlbumPosition(entry.track, position),
                albumDurationMs = entry.albumDurationMs,
                audioSource = currentAudioSource(),
                positionDiscontinuitySeq = positionDiscontinuitySeq,
            )
        }
    }

    private fun publishCurrentItem() {
        val index = player.currentMediaItemIndex
        val entry = queueEntries.getOrNull(index) ?: return
        val position = player.currentPosition.coerceIn(0L, entry.durationMs.coerceAtLeast(0L))
        _state.update {
            it.copy(
                currentTrack = entry.track,
                currentAlbumId = entry.albumId,
                currentIndex = index,
                queue = queueEntries,
                audioSource = currentAudioSource(),
                positionMs = position,
                trackDurationMs = entry.durationMs,
                albumPositionMs = PlaybackMapping.trackPositionToAlbumPosition(entry.track, position),
                albumDurationMs = entry.albumDurationMs,
                positionDiscontinuitySeq = positionDiscontinuitySeq,
            )
        }
    }

    /** 记录最近播放（同一首歌在一次会话内只记一次，避免重复累加）。 */
    private fun recordPlayed(entry: QueueEntry?) {
        if (entry == null || entry.track.id == lastRecordedTrackId) return
        lastRecordedTrackId = entry.track.id
        val trackUid = statsUidOf(entry)
        scope.launch {
            runCatching {
                albumRepository.markPlayed(entry.albumId, entry.track.id)
                statsRepository.recordTrackStarted(entry.albumId, trackUid)
            }.onFailure {
                Diag.log("Stats", "recordPlayed FAILED album=${entry.albumId} track=${entry.track.id}", it)
                Log.w(TAG, "记录播放统计失败", it)
            }
        }
    }

    /** 统计用的稳定 uid：未分割专辑的虚拟曲目用 album:<id>。 */
    private fun statsUidOf(entry: QueueEntry): String =
        entry.track.uid.ifBlank { "album:${entry.albumId}" }

    private fun ensureServiceStarted() {
        if (!serviceStartLogged) {
            serviceStartLogged = true
            Diag.log(TAG, "startForegroundService → PlaybackService（开始播放/后台播放）")
        }
        runCatching { PlaybackService.ensureStarted(appContext) }
            .onFailure {
                Diag.log(
                    "Service",
                    "startForegroundService FAILED: ${it.javaClass.simpleName}: ${it.message}",
                    it,
                )
            }
    }

    // ------------------------------------------------------------------ 错误与重试

    /** 取消尚未执行的 FLAC 恢复，并释放该媒体项的恢复额度（同一媒体项仍可重新恢复一次）。 */
    private fun invalidateFlacRecovery(reason: String) {
        if (flacRecoveryExecuting) return
        val job = flacRecoveryJob
        if (job == null || !job.isActive) return
        flacRecoveryToken++
        flacRecoveryJob = null
        job.cancel()
        recoveredFromFlacBufferForCurrentItem = false
        Diag.log(TAG, "flac recovery cancelled: $reason")
    }

    /** 供系统媒体会话入口（ForwardingPlayer 的 seek/stop）复用同一取消边界。 */
    internal fun cancelPendingFlacRecovery(reason: String) = invalidateFlacRecovery(reason)

    /**
     * FLAC 输入缓冲不足的错误由 Media3 静默处理（跳过样本 + 刷新解码器），不会进入
     * [onPlaybackError]；因此在这里按错误所属媒体项做一次普通音质恢复。
     */
    private fun onFlacCodecError(eventTime: AnalyticsListener.EventTime, error: Exception) {
        val index = eventTime.windowIndex
        if (index != player.currentMediaItemIndex || index !in 0 until player.mediaItemCount) return
        val mediaItem = player.getMediaItemAt(index)
        val mediaId = mediaItem.mediaId
        if (itemAudioOverride?.mediaId == mediaId) return
        val source = mediaItem.localConfiguration?.uri?.let(queueSources::get) ?: return
        val currentInputIsFlac = source.openedIsFlac ||
            player.audioFormat?.sampleMimeType == MimeTypes.AUDIO_FLAC
        if (!shouldRecoverFromFlacCodecError(
                error = error,
                currentInputIsFlac = currentInputIsFlac,
                isLocalAlbum = source.localTrackUid != null,
                alreadyRecovered = recoveredFromFlacBufferForCurrentItem,
            )
        ) {
            return
        }
        recoveredFromFlacBufferForCurrentItem = true
        val generation = queueGeneration
        val attempt = sourceAttemptGeneration
        Diag.log(
            TAG,
            "audio codec FLAC buffer too small; recover standard quality index=$index mediaId=$mediaId",
        )
        val token = ++flacRecoveryToken
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                yield()
                if (generation != queueGeneration || attempt != sourceAttemptGeneration ||
                    player.currentMediaItemIndex != index ||
                    player.currentMediaItem?.mediaId != mediaId
                ) {
                    Diag.log(TAG, "codec recovery skipped: item/source changed")
                    return@launch
                }
                flacRecoveryExecuting = true
                // 以真正执行恢复时的位置和播放意图为准（错误回调后可能又播放/暂停了几百毫秒）。
                val position = player.currentPosition
                val wasPlaying = player.playWhenReady
                val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }
                itemAudioOverride = ItemAudioOverride(
                    mediaId = mediaId,
                    forceOnline = true,
                    forceStandardQuality = true,
                )
                player.stop()
                player.setMediaItems(items, index, position)
                player.playWhenReady = wasPlaying
                _state.update { it.copy(isLoading = true, error = null) }
                player.prepare()
                Diag.log(TAG, "codec recovery prepare standard quality index=$index mediaId=$mediaId")
            } finally {
                flacRecoveryExecuting = false
                if (flacRecoveryToken == token) flacRecoveryJob = null
            }
        }
        flacRecoveryJob = job
        job.start()
    }

    private fun onPlaybackError(error: PlaybackException) {
        val source = player.currentMediaItem?.localConfiguration?.uri?.let { queueSources[it] }
        if (source?.localTrackUid != null) {
            val message = PlayerErrorMessages.forLocalPlaybackError(error)
            Diag.log(TAG, "local audio ERROR album=${source.album.id} " +
                "index=${player.currentMediaItemIndex} code=${error.errorCodeName} cause=${error.cause?.javaClass?.simpleName}")
            _state.update { it.copy(isLoading = false, isPlaying = false, error = message) }
            return
        }
        Log.w(TAG, "播放出错：${error.errorCodeName}(${error.errorCode})", error)
        val failedSource = source?.opened
        Diag.log(
            TAG,
            "player ERROR code=${error.errorCode} name=${error.errorCodeName} " +
                "index=${_state.value.currentIndex} source=$failedSource retried=$retriedForCurrentItem",
        )
        if (error.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK) {
            error.cause?.let { cause ->
                val frames = cause.stackTrace.take(4).joinToString(" <- ")
                Diag.log(TAG, "runtime cause=${cause.javaClass.name} at $frames")
            }
        }
        // FLAC 输入缓冲恢复已经是一次明确的普通音质尝试；它再失败就结束本次恢复并展示错误，
        // 不再走通用源切换（可能重新打开同一 P 的坏缓存）。
        val currentMediaId = player.currentMediaItem?.mediaId
        if (flacRecoveryShouldStopRetry(itemAudioOverride?.mediaId, currentMediaId)) {
            Diag.log(TAG, "FLAC recovery attempt failed; stop retry code=${error.errorCodeName}")
            _state.update {
                it.copy(
                    isLoading = false,
                    isPlaying = false,
                    error = PlayerErrorMessages.forPlaybackErrorCode(error.errorCode),
                )
            }
            return
        }
        if (!retriedForCurrentItem && source != null) {
            retriedForCurrentItem = true
            val retrySource = playbackRetrySource(
                error.errorCode,
                failedSource,
                hasLocalCache = failedSource != PlaybackAudioSource.LOCAL &&
                    audioCacheRepository.getCached(source.album) != null,
            )
            source.retrySource = retrySource
            source.opened = null
            source.refresh.set(retrySource == PlaybackAudioSource.ONLINE)
            _state.update { it.copy(isLoading = true, error = null) }
            val mediaId = player.currentMediaItem?.mediaId
            val generation = queueGeneration
            Diag.log(TAG, "audio retry index=${player.currentMediaItemIndex} from=$failedSource to=$retrySource")
            // Media3 在分发错误回调时仍在发布 IDLE 状态。
            scope.launch {
                yield()
                if (generation == queueGeneration && player.currentMediaItem?.mediaId == mediaId &&
                    player.playbackState == Player.STATE_IDLE
                ) player.prepare()
            }
            return
        }
        _state.update {
            it.copy(
                isLoading = false,
                isPlaying = false,
                error = PlayerErrorMessages.forPlaybackErrorCode(error.errorCode),
            )
        }
    }

    // ------------------------------------------------------------------ 播放器事件

    private inner class PlayerEvents : Player.Listener {

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            flushListeningStats()
            statsTrackUid = null
            statsAlbumId = null
            statsLastTickMs = 0L
            retriedForCurrentItem = false
            recoveredFromFlacBufferForCurrentItem = false
            if (itemAudioOverride?.mediaId != mediaItem?.mediaId) itemAudioOverride = null
            itemStartedAtMs = System.currentTimeMillis()
            itemReadyLogged = false
            itemBufferingLogged = false
            applyCurrentTrim()
            publishCurrentItem()
            persistSession()
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                recordPlayed(queueEntries.getOrNull(player.currentMediaItemIndex))
                // 播放列表首次装载已由 startQueue 记录，这里只记录真正的切歌（自动/手动/跳转）
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    val index = player.currentMediaItemIndex
                    val entry = queueEntries.getOrNull(index)
                    Diag.log(
                        TAG,
                        "transition index=$index trackId=${entry?.track?.id} " +
                            "clip=${entry?.track?.startMs}-${entry?.track?.endMs} reason=$reason",
                    )
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _state.update { it.copy(playWhenReady = playWhenReady) }
            // reason = Media3 Player.PLAY_WHEN_READY_CHANGE_REASON_*（用户操作/音频焦点丢失/
            // 耳机拔出/远程控制/播放结束）。事件驱动、频率极低，是「它自己暂停了」的唯一线索。
            Diag.log(
                TAG,
                "playWhenReady=$playWhenReady reason=$reason " +
                    "index=${player.currentMediaItemIndex} isPlaying=${player.isPlaying}",
            )
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            Diag.log(
                TAG,
                "isPlaying=$isPlaying index=${player.currentMediaItemIndex} " +
                    "pos=${player.currentPosition}ms",
            )
            _state.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) persistSession()
            if (isPlaying) {
                if (!pauseRequested) fadeVolumeTo(1f, PLAY_FADE_MS)
                ensureServiceStarted()
                statsLastTickMs = 0L
            } else {
                if (!pauseRequested) resetFade()
                flushListeningStats()
                statsLastTickMs = 0L
                publishProgress()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            normalization?.buffering = playbackState == Player.STATE_BUFFERING
            _state.update {
                it.copy(
                    // onIsLoadingChanged 也包含正常播放中的预读，不能用来判断等待。
                    isLoading = playbackState == Player.STATE_BUFFERING,
                    playWhenReady = player.playWhenReady,
                    isPlaying = player.isPlaying,
                )
            }
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    // 每首歌最多一条；转圈卡住时能看出卡在哪首/哪个位置。
                    if (!itemBufferingLogged) {
                        itemBufferingLogged = true
                        Diag.log(
                            TAG,
                            "audio BUFFERING index=${player.currentMediaItemIndex} " +
                                "pos=${player.currentPosition}ms playWhenReady=${player.playWhenReady}",
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    Diag.log(
                        TAG,
                        "queue ENDED index=${player.currentMediaItemIndex} " +
                            "size=${player.mediaItemCount}",
                    )
                    persistSession()
                }
                Player.STATE_READY -> {
                    publishProgress()
                    if (!itemReadyLogged) {
                        itemReadyLogged = true
                        // player.audioFormat 是当前压缩音轨（解码器输入）格式，不是 PCM 输出；
                        // PCM 采样率/声道以 dumpsys media.audio_flinger 的解码器/AudioTrack 为准。
                        player.audioFormat?.let { format ->
                            Diag.log(
                                TAG,
                                "audio format mime=${format.sampleMimeType ?: "?"} " +
                                    "codecs=${format.codecs ?: "?"} rate=${format.sampleRate} " +
                                    "ch=${format.channelCount} bitrate=${format.bitrate}",
                            )
                        }
                        Diag.log(
                            TAG,
                            "audio READY index=${player.currentMediaItemIndex} " +
                                "in ${System.currentTimeMillis() - itemStartedAtMs}ms",
                        )
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            onPlaybackError(error)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(repeatMode = repeatMode.toAppRepeatMode()) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(shuffle = shuffleModeEnabled) }
            applyQueueShuffleOrder(player.mediaItemCount)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            // 系统媒体会话或其它宿主的 Seek 也会走到这里：同一曲内跳转也要让待执行恢复失效。
            if (shouldCancelFlacRecoveryOnPositionDiscontinuity(reason)) {
                invalidateFlacRecovery("position discontinuity")
            }
            positionDiscontinuitySeq++
            publishProgress()
        }
    }

    /** 冷启动恢复出来、尚未 prepare 的播放会话。 */
    private data class PendingRestore(
        val albumId: Long,
        val entries: List<QueueEntry>,
        val index: Int,
        val positionMs: Long,
        val repeatMode: RepeatMode,
        val shuffle: Boolean,
    )


}

// ----------------------------------------------------------------------------
// 枚举 / 常量转换（文件级私有，避免污染公开 API）
// ----------------------------------------------------------------------------

private fun RepeatMode.toPlayerRepeatMode(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
}

private fun Int.toAppRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    else -> RepeatMode.OFF
}

private fun RepeatMode.nextRepeatMode(): RepeatMode = when (this) {
    RepeatMode.OFF -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

/** 诊断用：把队列的分曲裁剪区间压成一行（最多展示 6 个，避免长专辑刷屏）。 */
private fun clipSummary(specs: List<TrackPlaySpec>, maxItems: Int = 6): String {
    if (specs.isEmpty()) return "[]"
    val shown = specs.take(maxItems).joinToString(",") { spec -> "${spec.clipStartMs}-${spec.clipEndMs}" }
    return if (specs.size > maxItems) "[$shown,…+${specs.size - maxItems}]" else "[$shown]"
}
