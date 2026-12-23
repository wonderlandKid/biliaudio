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
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.data.repository.PlaybackStatsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import okhttp3.OkHttpClient
import org.json.JSONException

/** 单例播放引擎：唯一 ExoPlayer + 专辑分曲队列 + PlaybackState；语义见 docs/DESIGN.md 与 docs/DECISIONS.md。 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackEngine internal constructor(
    context: Context,
    private val scope: CoroutineScope,
    private val albumRepository: AlbumRepository,
    private val playlistRepository: PlaylistRepository,
    private val streamResolver: MediaStreamResolver,
    private val audioCacheRepository: AudioCacheRepository,
    private val statsRepository: PlaybackStatsRepository,
    private val preferOnlinePlayback: () -> Boolean = { false },
    private val normalization: Normalization?,
    sessionDatabase: QueueDatabase? = null,
    private val startService: (Context) -> Unit = { PlaybackService.ensureStarted(it) },
) : PlaybackController {

    companion object {
        private const val TAG = "Play"
        private const val PROGRESS_TICK_MS = 250L
        /** 播放中保存「上次会话」的节流间隔（暂停/切歌/seek 会立即保存）。 */
        private const val SESSION_SAVE_INTERVAL_MS = 5_000L
    }

    private val appContext: Context = context.applicationContext
    // ---- 上次播放会话（冷启动恢复队列/曲目/进度，恢复为暂停态） ----
    private val history = QueueSessions(appContext, scope, albumRepository, playlistRepository, sessionDatabase)
    override val sessions = history.sessions
    private var shuffleSeed = kotlin.random.Random.nextLong()
    private var replacing = false
    private class PendingSwitch(val key: String?, var play: Boolean)
    private var switching: PendingSwitch? = null
    /** 已恢复但尚未真正 prepare 的会话；用户播放/跳转/seek 时才解析音频流。 */
    private var pendingRestore = false
    private data class BeforePreview(
        val state: PlaybackState,
        val queue: PlaybackQueue,
        val pending: Boolean,
    )
    /** 草稿试听前的现场快照，非 null 即处于试听态（同时短路统计/会话）。 */
    private var beforePreview: BeforePreview? = null
    private var lastSessionSavedAtMs = 0L
    /** 拉流与通知栏封面加载共用的 OkHttp。 */
    internal val httpClient: OkHttpClient = MediaHttp.createClient()
    private val localAudioIndex = LocalAudioIndex(appContext)
    private val queueBuilder = PlaybackQueueBuilder(normalization)

    /** FLAC 恢复后只让该媒体项改走在线普通音质；手动换源或切歌清除。 */
    private data class ItemAudioOverride(
        val mediaId: String,
        val forceOnline: Boolean,
        val forceStandardQuality: Boolean,
    )

    // Media3 加载线程只读已提交的队列来源；实际流地址在打开媒体时解析。
    @Volatile private var queueSources: Map<Uri, AudioSource> = emptyMap()
    @Volatile private var tickets = emptyMap<String, Ticket>()
    private var queueGeneration = 0L
    private val recovery = PlaybackRecovery(scope)
    @Volatile private var itemAudioOverride: ItemAudioOverride? = null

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

    private val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
        .setDataSourceFactory(audioDataSourceFactory)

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
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(5_000L)
        .setSeekForwardIncrementMs(5_000L)
        // 多 P 队列：不暂停在单个 MediaItem 末尾，直接预加载下一分 P。
        .setPauseAtEndOfMediaItems(false)
        .build()

    /** 供 [PlaybackService] 构建 MediaSession 使用（同一个 ExoPlayer 实例）。 */
    internal val exoPlayer: ExoPlayer get() = player

    private val fader = PlaybackVolumeFader(scope = scope, applyVolume = { player.volume = it })
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private var queue = PlaybackQueue.Empty
    private val preparation = LatestTask(scope)
    /** 当前曲目是否已经因播放错误强制刷新过一次（每条曲目最多一次）。 */
    private var retriedForCurrentItem = false
    /** 当前曲目是否已经因 FLAC 输入缓冲不足切到普通音质（每条曲目最多一次）。 */
    private var recoveredFromFlacBufferForCurrentItem = false
    private val statsTracker = PlaybackStatsTracker(
        scope = scope,
        isPreviewing = { beforePreview != null },
        onTrackPlayed = { albumId, trackId -> albumRepository.markPlayed(albumId, trackId) },
        onTrackStarted = { albumId, trackUid -> statsRepository.recordTrackStarted(albumId, trackUid) },
        onListeningTime = { albumId, trackUid, deltaMs ->
            statsRepository.addListeningTime(albumId, trackUid, deltaMs)
        },
    )

    // ---- 诊断计时（Diag tag = "Play"，避免噪音：每首歌切换最多 2~3 行） ----
    private var itemStartedAtMs = 0L
    private var itemReadyLogged = false
    private var itemBufferingLogged = false
    /** 播放器位置离散事件（seek/循环等）序号，随播放状态一起发布给歌词时钟。 */
    private var discontinuityCount = 0L
    /** 前台播放服务是否已拉起过（避免重复日志）。 */
    private var serviceStartLogged = false

    init {
        player.addListener(PlayerEvents())
        player.addAnalyticsListener(AudioCodecEvents())
        fader.syncVolume()
        startProgressTicker()
        restoreLastSession()
        watchSources()
    }

    /** Media3 对超缓冲 FLAC 样本只静默刷新解码器；这里捕获并做一次当前媒体项的普通音质恢复。 */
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
        launchOperation(targetKey = "album:$albumId") {
            Diag.log(TAG, "playAlbum album=$albumId startIndex=$startTrackIndex")
            // 重新播放时从 DB 取最新专辑（换封面后控制中心 artwork 要跟着变）
            val album = requireAlbum(albumId)
            val entries = albumQueue(album)
            startQueue(PlaybackQueue(album, entries), startTrackIndex.coerceIn(0, entries.lastIndex), 0L, autoPlay = play)
        }
    }

    private suspend fun albumQueue(album: Album): List<QueueEntry> {
        val tracks = albumRepository.getTracks(album.id).ifEmpty { listOf(album.wholeAlbumTrack()) }
        currentCoroutineContext().ensureActive()
        return PlaybackMapping.buildQueueEntries(album, tracks)
    }

    override fun playTrack(albumId: Long, trackId: Long) {
        launchOperation(targetKey = "album:$albumId") {
            Diag.log(TAG, "playTrack album=$albumId track=$trackId")
            val album = requireAlbum(albumId)
            val entries = albumQueue(album)
            val targetIndex = entries.indexOfFirst { it.track.id == trackId }
            require(targetIndex >= 0) { "歌曲不存在或已被删除" }
            startQueue(PlaybackQueue(album, entries), targetIndex, 0L, autoPlay = play)
        }
    }

    override fun playSongs(songs: List<TrackWithAlbum>, startIndex: Int) =
        prepareSongs(songs, startIndex, preShuffled = false)

    override fun playShuffledSongs(songs: List<TrackWithAlbum>, startIndex: Int) =
        prepareSongs(songs, startIndex, preShuffled = true)

    override fun playPlaylist(playlistId: Long, songs: List<TrackWithAlbum>, startIndex: Int) =
        prepareSongs(songs, startIndex, false, "playlist:$playlistId")

    private fun prepareSongs(songs: List<TrackWithAlbum>, startIndex: Int, preShuffled: Boolean, contextKey: String = "other") {
        launchOperation(targetKey = contextKey) {
            val albums = songs.associate { it.album.id to it.album }
            val command = if (preShuffled) "playShuffledSongs" else "playSongs"
            Diag.log(TAG, "$command songs=${songs.size} startIndex=$startIndex albums=${albums.size}")
            require(songs.isNotEmpty()) { "没有可播放的歌曲" }
            val artist = songs.first().album.artist.trim().ifBlank { "未知艺术家" }
            val playlist = contextKey.substringAfter("playlist:", "").toLongOrNull()
            val key = when {
                preShuffled -> "artist:$artist"
                playlist != null -> contextKey
                else -> "library"
            }
            val title = when {
                preShuffled -> artist
                playlist != null -> playlistRepository.playlists.first().first { it.id == playlist }.name
                else -> "音乐库"
            }
            startQueue(
                PlaybackQueue(PlaybackMapping.buildQueueEntries(songs), albums, key, preShuffled, title),
                startIndex = startIndex.coerceIn(0, songs.lastIndex),
                startPositionMs = 0L,
                autoPlay = play,
            )
        }
    }

    override fun togglePlayPause() {
        if (switching != null || pendingRestore) {
            if (_state.value.showPause) pause() else play()
            return
        }
        if (player.playbackState == Player.STATE_ENDED ||
            (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0)
        ) {
            play()
            return
        }
        val goingToPlay = !player.playWhenReady || fader.pauseRequested
        Diag.log(TAG, "cmd togglePlayPause → ${if (goingToPlay) "play" else "pause"} " +
            "index=${player.currentMediaItemIndex} pos=${player.currentPosition}ms")
        if (goingToPlay) play() else pause()
    }

    override fun play() {
        switching?.let { request ->
            request.play = true
            _state.update { it.copy(playWhenReady = true) }
            return
        }
        if (pendingRestore) {
            resumeRestoredSession()
            return
        }
        if (queue.entries.isEmpty()) return
        if (fader.pauseRequested) {
            fader.clearPauseRequested()
            fader.fadeTo(1f, PlaybackVolumeFader.PLAY_FADE_MS)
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
        switching?.let {
            it.play = false
            if (!pendingRestore) _state.update { state -> state.copy(playWhenReady = false) }
        }
        if (pendingRestore) {
            if (switching?.key != queue.contextKey && switching != null) {
                _state.update { it.copy(playWhenReady = false) }
                return
            }
            if (_state.value.showPause) cancelQueuePreparation()
            return
        }
        if (fader.pauseRequested) return
        if (!player.isPlaying || fader.gain == 0f) {
            pauseImmediately()
            return
        }
        fader.markPauseRequested()
        Diag.log(TAG, "pause fade index=${player.currentMediaItemIndex}")
        fader.fadeTo(0f, PlaybackVolumeFader.PAUSE_FADE_MS) {
            fader.clearPauseRequested()
            player.pause()
        }
    }

    internal fun pauseImmediately() {
        switching?.play = false
        if (pendingRestore && _state.value.showPause) cancelQueuePreparation()
        fader.reset()
        player.pause()
    }

    override fun next() = skipItem(forward = true)

    override fun previous() = skipItem(forward = false)

    private fun skipItem(forward: Boolean) {
        keepCurrentQueue()
        if (pendingRestore) {
            resumeRestoredSession { if (forward) next() else previous() }
            return
        }
        val direction = if (forward) "next" else "previous"
        cancelPendingFlacRecovery(direction)
        Diag.log(TAG, "cmd $direction index=${player.currentMediaItemIndex} pos=${player.currentPosition}ms " +
            "shuffle=${player.shuffleModeEnabled} repeat=${player.repeatMode}")
        val target = skipTarget(
            index = player.currentMediaItemIndex,
            count = player.mediaItemCount,
            forward = forward,
            positionMs = player.currentPosition,
            shuffle = player.shuffleModeEnabled,
            repeatAll = player.repeatMode == Player.REPEAT_MODE_ALL,
        )
        val needsPrepare = player.playbackState == Player.STATE_IDLE
        when (target) {
            SkipTarget.Ignore -> return
            SkipTarget.Restart -> player.seekTo(0)
            SkipTarget.Shuffled -> if (forward) player.seekToNext() else player.seekToPrevious()
            is SkipTarget.Item -> player.seekToDefaultPosition(target.index)
        }
        if (needsPrepare) play()
    }

    override fun seekToTrackPosition(positionMs: Long) {
        keepCurrentQueue()
        if (pendingRestore) {
            resumeRestoredSession(autoPlay = false) { seekToTrackPosition(positionMs) }
            return
        }
        cancelPendingFlacRecovery("seek track")
        val entry = queue.entries.getOrNull(player.currentMediaItemIndex) ?: return
        val target = positionMs.coerceIn(0L, entry.durationMs.coerceAtLeast(0L))
        Diag.log(TAG, "cmd seek index=${player.currentMediaItemIndex} target=${target}ms " +
            "from=${player.currentPosition}ms")
        player.seekTo(target)
        publishProgress()
        persistSession()
    }

    override fun previewDraft(draft: DraftPlayback) {
        cancelPreparation()
        if (beforePreview == null) {
            if (!pendingRestore) publishProgress()
            persistSession()
            beforePreview = BeforePreview(_state.value, queue, pendingRestore)
        }
        Diag.log(TAG, "preview album=${draft.album.id} loop=${draft.loop} count=${draft.tracks.size}")
        startQueue(
            PlaybackQueue(draft.album, PlaybackMapping.buildQueueEntries(draft.album, draft.tracks)),
            startIndex = draft.index,
            startPositionMs = draft.positionMs,
            autoPlay = draft.play,
            preview = draft,
        )
    }

    override fun finishPreview(owner: String, saved: Boolean) {
        val old = beforePreview ?: return
        if (_state.value.previewOwner != owner) return
        Diag.log(TAG, "preview finish saved=$saved")
        if (saved) {
            finishSavedPreview()
        } else if (old.queue.entries.isEmpty() || old.pending) {
            restorePreviewSnapshot(old)
        } else {
            startQueue(old.queue, old.state.currentIndex, old.state.positionMs,
                autoPlay = old.state.playWhenReady, restoring = true)
        }
    }

    private fun finishSavedPreview() {
        // 保存失败沿用既有清理时机，不新增回滚路径。
        val album = queue.albums.values.single()
        launchOperation {
            val entries = albumQueue(album)
            val track = _state.value.currentTrack ?: return@launchOperation
            val target = PlaybackMapping.clampAlbumPosition(track.startMs + player.currentPosition, album.durationMs)
            val start = PlaybackMapping.previewStart(entries, album.id, target)
            startQueue(PlaybackQueue(album, entries), start?.index ?: 0,
                start?.positionMs ?: 0L,
                autoPlay = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
                restoring = true)
        }
    }

    private fun restorePreviewSnapshot(old: BeforePreview) {
        // clearMediaItems 后再恢复旧状态，顺序保持原样。
        player.pause()
        recovery.cancel()
        player.clearMediaItems()
        restorePlaybackMode(old.state)
        queue = old.queue
        queueSources = emptyMap()
        pendingRestore = old.pending
        _state.value = old.state.copy(isLoading = false)
        beforePreview = null
    }

    private fun restorePlaybackMode(state: PlaybackState) {
        player.repeatMode = state.repeatMode.toPlayerRepeatMode()
        player.shuffleModeEnabled = state.shuffle
    }

    override fun jumpToQueueIndex(index: Int) {
        val selected = queue.entries.getOrNull(index) ?: return
        keepCurrentQueue()
        if (pendingRestore) {
            resumeRestoredSession(selectedUid = selected.track.uid)
            return
        }
        cancelPendingFlacRecovery("jump queue")
        Diag.log(TAG, "cmd jump queueIndex=$index size=${queue.entries.size} " +
            "track=${selected.track.id}")
        player.seekToDefaultPosition(index)
        play()
    }

    override fun cyclePlaybackMode() {
        Diag.log(TAG, "cmd cyclePlaybackMode from=${_state.value.playbackMode}")
        val next = _state.value.nextPlaybackMode()
        if (next.shuffle) shuffleSeed = kotlin.random.Random.nextLong()
        restorePlaybackMode(next)
        persistSession()
    }

    override fun switchAudioSource(source: PlaybackAudioSource) {
        if (pendingRestore) {
            resumeRestoredSession(autoPlay = false) { switchAudioSource(source) }
            return
        }
        if (queue.entries.getOrNull(player.currentMediaItemIndex)?.isLocalAlbum == true) return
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
        if (fader.pauseRequested) pauseImmediately()
        val wasPlaying = player.playWhenReady
        resetSourceRecovery()
        audio.requested = source
        audio.retrySource = null
        audio.opened = null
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
        val previous = queue
        queue = previous.renameAlbum(albumId, title, artist)
        if (queue === previous) return
        val updated = queue.entries
        if (!pendingRestore) {
            // URI 和裁剪区间保持一致，Media3 就地更新媒体项及其通知栏元数据。
            for (index in updated.indices) {
                val entry = updated[index]
                if (entry == previous.entries[index]) continue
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
        persistSession()
        Diag.log(TAG, "queue album metadata updated album=$albumId pendingRestore=$pendingRestore")
    }
    // ------------------------------------------------------------------ 队列准备
    private fun cancelPreparation() {
        switching = null
        preparation.cancel()
        _state.update { it.copy(preparingKey = null) }
    }

    /** 仍可见的旧队列收到点歌或定位操作时，以这次操作为准。 */
    private fun keepCurrentQueue() {
        if (switching == null) return
        cancelPreparation()
        _state.update { it.copy(isLoading = player.playbackState == Player.STATE_BUFFERING,
            playWhenReady = player.playWhenReady, audioSource = currentAudioSource()) }
        Diag.log(TAG, "queue preparation superseded by current queue command")
    }

    private fun cancelQueuePreparation() {
        cancelPreparation()
        _state.update { it.copy(isLoading = false, playWhenReady = false) }
        Diag.log(TAG, "queue preparation cancelled pendingRestore=$pendingRestore")
    }

    /** 启动一次“准备队列”的任务（新的操作会取消上一次尚未完成的准备）。 */
    private fun launchOperation(autoPlay: Boolean = true, targetKey: String? = null, block: suspend PendingSwitch.() -> Unit) {
        val request = PendingSwitch(targetKey, autoPlay)
        switching = request
        preparation.launch {
            try {
                history.ready.await()
                ensureActive()
                _state.update {
                    it.copy(isLoading = true, error = null,
                        preparingKey = targetKey.takeIf { request.play },
                        playWhenReady = if (pendingRestore) request.play else it.playWhenReady)
                }
                request.block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                ensureActive()
                Log.w(TAG, "准备播放失败", error)
                Diag.log(TAG, "prepare FAILED index=${_state.value.currentIndex} " +
                    "queue=${queue.entries.size}: ${error.javaClass.simpleName}: ${error.message}", error)
                _state.update {
                    it.copy(
                        isLoading = false,
                        preparingKey = null,
                        isPlaying = player.isPlaying,
                        playWhenReady = player.playWhenReady,
                        error = PlayerErrorMessages.forException(error),
                    )
                }
            } finally {
                if (switching === request) switching = null
            }
        }
    }

    private suspend fun readAlbum(albumId: Long): Album? {
        val album = albumRepository.getAlbum(albumId)
        currentCoroutineContext().ensureActive()
        return album
    }

    private suspend fun requireAlbum(albumId: Long): Album =
        readAlbum(albumId) ?: throw IllegalStateException("专辑不存在或已被删除")

    private fun startQueue(
        nextQueue: PlaybackQueue,
        startIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean,
        preview: DraftPlayback? = null,
        restoring: Boolean = false,
    ) {
        val generation = ++queueGeneration
        val built = queueBuilder.build(nextQueue, generation, preview)
        val items = built.mediaItems
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        val safePosition = startPositionMs.coerceAtLeast(0L)

        // setMediaItems 会同步回调旧/新媒体状态，提交完成前不能拿它覆盖任一书签。
        if (preview == null && beforePreview == null && !pendingRestore) {
            publishProgress()
            persistSession()
        }
        replacing = true
        try {
            installQueue(nextQueue, safeIndex, safePosition, autoPlay, preview, restoring, built)
        } finally {
            replacing = false
        }
        if (preview == null) {
            val completed = !autoPlay && history[nextQueue.contextKey]?.cursor?.completed == true
            history.stage(nextQueue, _state.value, shuffleSeed, completed)
            if (player.playbackState == Player.STATE_READY) persistSession()
            lastSessionSavedAtMs = SystemClock.elapsedRealtime()
        }
    }

    private fun installQueue(
        nextQueue: PlaybackQueue,
        safeIndex: Int,
        safePosition: Long,
        autoPlay: Boolean,
        preview: DraftPlayback?,
        restoring: Boolean,
        built: QueueBuild,
    ) {
        val entries = nextQueue.entries
        val items = built.mediaItems
        val specs = built.specs
        statsTracker.resetListeningStats()
        if (preview != null) {
            player.shuffleModeEnabled = false
            player.repeatMode = if (preview.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        } else {
            val saved = history[nextQueue.contextKey]?.cursor
            shuffleSeed = saved?.seed ?: kotlin.random.Random.nextLong()
            val mode = saved?.session
            if (mode != null) {
                player.repeatMode = mode.repeatMode.toPlayerRepeatMode()
                player.shuffleModeEnabled = mode.shuffle
            } else {
                beforePreview?.let { restorePlaybackMode(it.state) }
            }
            beforePreview = null
        }
        queue = nextQueue
        tickets = built.tickets
        queueSources = built.sources
        pendingRestore = false
        resetSourceRecovery()
        statsTracker.resetRecordedTrack(if (restoring) entries[safeIndex].track.id else null)
        itemStartedAtMs = System.currentTimeMillis()
        itemReadyLogged = false
        itemBufferingLogged = false
        fader.reset()
        if (!autoPlay) player.pause()
        player.setMediaItems(items, safeIndex, safePosition)
        applyQueueShuffleOrder(items.size)
        player.prepare()
        if (autoPlay) {
            player.play()
            if (player.isPlaying && fader.gain == 0f) {
                fader.fadeTo(1f, PlaybackVolumeFader.PLAY_FADE_MS)
            }
        }

        val entry = entries[safeIndex]
        _state.value = nextQueue.initialState(
            index = safeIndex,
            positionMs = safePosition,
            repeatMode = player.repeatMode.toAppRepeatMode(),
            shuffle = player.shuffleModeEnabled,
            previewOwner = preview?.owner,
            discontinuityCount = discontinuityCount,
            isPlaying = player.isPlaying,
            isLoading = player.playbackState == Player.STATE_BUFFERING,
            playWhenReady = player.playWhenReady,
        )
        Diag.log(
            TAG,
            "startQueue album=${entry.albumId} tracks=${entries.size} startIndex=$safeIndex " +
                "startPos=${safePosition}ms albumMs=${entry.albumDurationMs} clips=${clipSummary(specs)} " +
                "preShuffled=${nextQueue.preShuffled} ids=${queueIdSummary(entries)}",
        )
        statsTracker.recordPlayed(entry)
        if (autoPlay) ensureServiceStarted()
    }

    /** 队列替换/模式切换后重建随机遍历顺序：预洗牌队列保持内置顺序，普通队列重建默认随机序。 */
    private fun applyQueueShuffleOrder(itemCount: Int) {
        if (!player.shuffleModeEnabled) return
        player.setShuffleOrder(
            if (queue.preShuffled) ShuffleOrder.UnshuffledShuffleOrder(itemCount)
            else ShuffleOrder.DefaultShuffleOrder(itemCount, shuffleSeed),
        )
    }
    // ------------------------------------------------------------------ 上次会话恢复
    /** 冷启动恢复上次会话状态（暂停态）；不解析音频流，用户播放/切歌/seek 时再由 resume 准备。 */
    private fun restoreLastSession() {
        preparation.launch {
            history.ready.await()
            val bookmark = history.latest ?: return@launch
            try {
                val restoredQueue = history.resolve(bookmark.key, bookmark.order) ?: return@launch
                val cursor = bookmark.cursor
                val target = restoredQueue.locate(cursor)
                queue = restoredQueue
                shuffleSeed = cursor.seed
                val restored = queue.initialState(target.index, target.positionMs,
                    cursor.session.repeatMode, cursor.session.shuffle)
                restorePlaybackMode(restored)
                pendingRestore = true
                _state.value = restored
                Diag.log(TAG, "session restored count=${sessions.value.size} index=${target.index}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "session restore failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun wantsPlayback() =
        player.playWhenReady && !fader.pauseRequested && player.playbackState != Player.STATE_ENDED

    override fun switchSession(key: String) = selectSession(key, forcePlay = false)
    override fun resumeSession(key: String) = selectSession(key, forcePlay = true)

    private fun selectSession(key: String, forcePlay: Boolean) {
        if (history.active == key && beforePreview == null && queue.entries.isNotEmpty() &&
            (player.playerError == null || history[key] == null)) {
            keepCurrentQueue()
            if (forcePlay) play()
            return
        }
        val bookmark = history[key] ?: return
        val intent = forcePlay || wantsPlayback()
        launchOperation(intent, key) {
            val targetQueue = history.resolve(key, bookmark.order)
            currentCoroutineContext().ensureActive()
            if (targetQueue == null) {
                history.remove(key)
                if (history.active == null && history.latest != null) {
                    selectSession(checkNotNull(history.latest).key, forcePlay = play)
                    return@launchOperation
                }
                error("队列已没有可播放的歌曲")
            }
            val target = targetQueue.locate(bookmark.cursor)
            startQueue(targetQueue, target.index, target.positionMs,
                autoPlay = play, restoring = !bookmark.cursor.completed || !play)
        }
    }

    override fun removeSession(key: String) {
        val wasActive = history.active == key
        if (!wasActive && history[key] == null) return
        if (wasActive || switching?.key == key) cancelPreparation()
        history.remove(key)
        if (!wasActive || beforePreview != null) {
            if (!preparation.isActive) _state.update { it.copy(isLoading = player.playbackState == Player.STATE_BUFFERING) }
            return
        }
        val keepPlaying = wantsPlayback()
        pendingRestore = false
        player.pause()
        queue = PlaybackQueue.Empty
        player.clearMediaItems()
        queueSources = emptyMap()
        tickets = emptyMap()
        _state.value = PlaybackState()
        history.latest?.let { selectSession(it.key, forcePlay = keepPlaying) }
    }

    private fun watchSources() {
        scope.launch {
            history.ready.await()
            combine(albumRepository.albums, playlistRepository.playlists) { albums, lists ->
                albums.mapTo(hashSetOf()) { "album:${it.id}" }.apply {
                    lists.forEach { add("playlist:${it.id}") }
                }
            }.collect { valid ->
                sessions.value.filter { (it.isAlbum || it.key.startsWith("playlist:")) && it.key !in valid }
                    .sortedBy { it.active }.forEach { removeSession(it.key) }
            }
        }
    }

    /** 真正 prepare 恢复队列；autoPlay=false 时保持暂停，after 在恢复完成后执行。 */
    private fun resumeRestoredSession(autoPlay: Boolean = true, selectedUid: String? = null, after: (() -> Unit)? = null) {
        val state = _state.value
        val albumId = checkNotNull(state.currentAlbumId)
        Diag.log(TAG, "session RESUME album=$albumId index=${state.currentIndex} " +
            "pos=${state.positionMs}ms autoPlay=$autoPlay")
        launchOperation(autoPlay, queue.contextKey) {
            val bookmark = checkNotNull(history[queue.contextKey])
            val refreshed = history.resolve(bookmark.key, bookmark.order) ?: error("队列已没有可播放的歌曲")
            val target = if (selectedUid == null) refreshed.locate(bookmark.cursor) else {
                val index = refreshed.entries.indexOfFirst { it.track.uid == selectedUid }
                check(index >= 0) { "所选曲目已移除" }
                QueueTarget(index, 0)
            }
            startQueue(
                refreshed,
                startIndex = target.index,
                startPositionMs = target.positionMs,
                autoPlay = play,
                restoring = selectedUid == null,
            )
            if (switching === this) switching = null
            after?.invoke()
        }
    }

    /** 保存当前播放会话（轻量 JSON，5 秒节流；暂停/切歌/seek/播完会立即保存）。 */
    private fun persistSession() {
        if (beforePreview != null || replacing || queue.contextKey != history.active) return
        if (!pendingRestore && player.playbackState != Player.STATE_READY && player.playbackState != Player.STATE_ENDED) return
        lastSessionSavedAtMs = SystemClock.elapsedRealtime()
        val completed = player.playbackState == Player.STATE_ENDED ||
            (!player.isPlaying && history.isCompleted(queue.contextKey))
        history.save(_state.value, completed, shuffleSeed)
    }

    // ------------------------------------------------------------------ 状态同步
    private fun startProgressTicker() {
        scope.launch {
            while (isActive) {
                if (player.isPlaying) {
                    publishProgress()
                    statsTracker.accumulateListeningStats {
                        queue.entries.getOrNull(player.currentMediaItemIndex)
                    }
                    if (SystemClock.elapsedRealtime() - lastSessionSavedAtMs >= SESSION_SAVE_INTERVAL_MS) {
                        persistSession()
                    }
                } else {
                    statsTracker.flushListeningStats()
                    statsTracker.resetTickAnchor()
                }
                delay(PROGRESS_TICK_MS)
            }
        }
    }

    private fun currentAudioSource() =
        player.currentMediaItem?.localConfiguration?.uri?.let { queueSources[it]?.opened }

    private fun publishProgress(itemChanged: Boolean = false) {
        val index = player.currentMediaItemIndex
        val entry = queue.entries.getOrNull(index) ?: return
        val position = player.currentPosition.coerceIn(0L, entry.durationMs.coerceAtLeast(0L))
        _state.update { state ->
            val current = if (!itemChanged) state else state.copy(
                currentTrack = entry.track,
                currentAlbumId = entry.albumId,
                currentIndex = index,
                queue = queue.entries,
            )
            current.copy(
                positionMs = position,
                trackDurationMs = entry.durationMs,
                albumPositionMs = PlaybackMapping.trackPositionToAlbumPosition(entry.track, position),
                albumDurationMs = entry.albumDurationMs,
                audioSource = currentAudioSource(),
                positionDiscontinuitySeq = discontinuityCount,
            )
        }
    }

    private fun ensureServiceStarted() {
        if (!serviceStartLogged) {
            serviceStartLogged = true
            Diag.log(TAG, "startForegroundService → PlaybackService（开始播放/后台播放）")
        }
        runCatching { startService(appContext) }.onFailure {
            Diag.log("Service", "startForegroundService FAILED: ${it.javaClass.simpleName}: ${it.message}", it)
        }
    }
    // ------------------------------------------------------------------ 错误与重试
    // 仅新队列和显式换源清空覆盖。单曲重播仍需保留已选的 AAC 降级。
    private fun resetSourceRecovery() {
        recovery.cancel()
        retriedForCurrentItem = false
        recoveredFromFlacBufferForCurrentItem = false
        itemAudioOverride = null
    }

    internal fun cancelPendingFlacRecovery(reason: String) {
        if (!recovery.flacPending) return
        recovery.cancel()
        Diag.log(TAG, "flac recovery cancelled: $reason")
    }

    internal fun stopFromSession() {
        cancelQueuePreparation()
        recovery.cancel()
        player.stop()
    }

    /** FLAC 输入缓冲不足不进入 [onPlaybackError]；这里按当前媒体项做一次普通音质恢复。 */
    private fun onFlacCodecError(eventTime: AnalyticsListener.EventTime, error: Exception) {
        val index = eventTime.windowIndex
        if (index != player.currentMediaItemIndex || index !in 0 until player.mediaItemCount) return
        val mediaItem = player.getMediaItemAt(index)
        val mediaId = mediaItem.mediaId
        if (itemAudioOverride?.mediaId == mediaId) return
        val source = mediaItem.localConfiguration?.uri?.let(queueSources::get) ?: return
        val currentInputIsFlac = source.openedIsFlac ||
            player.audioFormat?.sampleMimeType == MimeTypes.AUDIO_FLAC
        val recover = shouldRecoverFromFlacCodecError(
            error = error,
            currentInputIsFlac = currentInputIsFlac,
            isLocalAlbum = source.localTrackUid != null,
            alreadyRecovered = recoveredFromFlacBufferForCurrentItem,
        )
        if (!recover) return
        Diag.log(TAG, "audio codec FLAC buffer too small; recover standard quality index=$index mediaId=$mediaId")
        recovery.schedule(flac = true) {
            if (player.currentMediaItemIndex != index || player.currentMediaItem?.mediaId != mediaId) return@schedule
            recoveredFromFlacBufferForCurrentItem = true
            // 以真正执行恢复时的位置和播放意图为准（错误回调后可能又播放/暂停了几百毫秒）。
            val position = player.currentPosition
            val wasPlaying = player.playWhenReady
            val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }
            itemAudioOverride = ItemAudioOverride(mediaId = mediaId, forceOnline = true, forceStandardQuality = true)
            player.stop()
            player.setMediaItems(items, index, position)
            player.playWhenReady = wasPlaying
            _state.update { it.copy(isLoading = true, error = null) }
            player.prepare()
            Diag.log(TAG, "codec recovery prepare standard quality index=$index mediaId=$mediaId")
        }
    }

    private fun onPlaybackError(error: PlaybackException) {
        val source = player.currentMediaItem?.localConfiguration?.uri?.let { queueSources[it] }
        if (source?.localTrackUid != null) {
            handleLocalPlaybackError(error, source)
            return
        }
        Log.w(TAG, "播放出错：${error.errorCodeName}(${error.errorCode})", error)
        val failedSource = source?.opened
        logPlaybackError(error, failedSource)
        // FLAC 输入缓冲恢复已经是一次明确的普通音质尝试；它再失败就结束本次恢复并展示错误，
        // 不再走通用源切换（可能重新打开同一 P 的坏缓存）。
        val currentMediaId = player.currentMediaItem?.mediaId
        if (flacRecoveryShouldStopRetry(itemAudioOverride?.mediaId, currentMediaId)) {
            Diag.log(TAG, "FLAC recovery attempt failed; stop retry code=${error.errorCodeName}")
            publishPlaybackError(error.errorCode)
            return
        }
        if (!retriedForCurrentItem && source != null) {
            retryPlayback(error.errorCode, source, failedSource)
            return
        }
        publishPlaybackError(error.errorCode)
    }

    private fun handleLocalPlaybackError(error: PlaybackException, source: AudioSource) {
        val message = PlayerErrorMessages.forLocalPlaybackError(error)
        Diag.log(TAG, "local audio ERROR album=${source.album.id} " +
            "index=${player.currentMediaItemIndex} code=${error.errorCodeName} cause=${error.cause?.javaClass?.simpleName}")
        _state.update { it.copy(isLoading = false, isPlaying = false, error = message) }
    }

    private fun logPlaybackError(error: PlaybackException, failedSource: PlaybackAudioSource?) {
        Diag.log(TAG, "player ERROR code=${error.errorCode} name=${error.errorCodeName} " +
            "index=${_state.value.currentIndex} source=$failedSource retried=$retriedForCurrentItem")
        if (error.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK) {
            error.cause?.let { cause ->
                val frames = cause.stackTrace.take(4).joinToString(" <- ")
                Diag.log(TAG, "runtime cause=${cause.javaClass.name} at $frames")
            }
        }
    }

    private fun retryPlayback(errorCode: Int, source: AudioSource, failedSource: PlaybackAudioSource?) {
        retriedForCurrentItem = true
        val retrySource = playbackRetrySource(
            errorCode,
            failedSource,
            hasLocalCache = failedSource != PlaybackAudioSource.LOCAL &&
                audioCacheRepository.getCached(source.album) != null,
        )
        val mediaId = player.currentMediaItem?.mediaId
        recovery.schedule(flac = false) {
            if (player.currentMediaItem?.mediaId != mediaId || player.playbackState != Player.STATE_IDLE) return@schedule
            Diag.log(TAG, "audio retry index=${player.currentMediaItemIndex} from=$failedSource to=$retrySource")
            source.retrySource = retrySource
            source.opened = null
            source.refresh.set(retrySource == PlaybackAudioSource.ONLINE)
            _state.update { it.copy(isLoading = true, error = null) }
            player.prepare()
        }
    }

    private fun publishPlaybackError(errorCode: Int) {
        _state.update {
            it.copy(isLoading = false, isPlaying = false, error = PlayerErrorMessages.forPlaybackErrorCode(errorCode))
        }
    }
    // ------------------------------------------------------------------ 播放器事件
    private inner class PlayerEvents : Player.Listener {

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            recovery.cancel()
            statsTracker.onItemTransition()
            retriedForCurrentItem = false
            recoveredFromFlacBufferForCurrentItem = false
            if (itemAudioOverride?.mediaId != mediaItem?.mediaId) itemAudioOverride = null
            itemStartedAtMs = System.currentTimeMillis()
            itemReadyLogged = false
            itemBufferingLogged = false
            publishProgress(itemChanged = true)
            persistSession()
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                statsTracker.recordPlayed(queue.entries.getOrNull(player.currentMediaItemIndex))
                // 播放列表首次装载已由 startQueue 记录，这里只记录真正的切歌（自动/手动/跳转）
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    val index = player.currentMediaItemIndex
                    val entry = queue.entries.getOrNull(index)
                    Diag.log(TAG, "transition index=$index trackId=${entry?.track?.id} " +
                        "clip=${entry?.track?.startMs}-${entry?.track?.endMs} reason=$reason")
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _state.update { it.copy(playWhenReady = playWhenReady) }
            // 事件驱动、频率极低，是「它自己暂停了」的唯一线索（用户/焦点/耳机/远程/结束）。
            Diag.log(TAG, "playWhenReady=$playWhenReady reason=$reason " +
                "index=${player.currentMediaItemIndex} isPlaying=${player.isPlaying}")
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            Diag.log(TAG, "isPlaying=$isPlaying index=${player.currentMediaItemIndex} pos=${player.currentPosition}ms")
            normalization?.isPlaying = isPlaying
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                if (history.isCompleted(queue.contextKey)) persistSession()
                if (!fader.pauseRequested) fader.fadeTo(1f, PlaybackVolumeFader.PLAY_FADE_MS)
                ensureServiceStarted()
                statsTracker.resetTickAnchor()
            } else {
                if (!fader.pauseRequested) fader.reset()
                statsTracker.flushListeningStats()
                statsTracker.resetTickAnchor()
                publishProgress()
                persistSession()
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
                        Diag.log(TAG, "audio BUFFERING index=${player.currentMediaItemIndex} " +
                            "pos=${player.currentPosition}ms playWhenReady=${player.playWhenReady}")
                    }
                }
                Player.STATE_ENDED -> {
                    Diag.log(TAG, "queue ENDED index=${player.currentMediaItemIndex} size=${player.mediaItemCount}")
                    publishProgress()
                    persistSession()
                }
                Player.STATE_READY -> {
                    publishProgress()
                    persistSession()
                    if (!itemReadyLogged) {
                        itemReadyLogged = true
                        // player.audioFormat 是当前压缩音轨（解码器输入）格式，不是 PCM 输出；
                        // PCM 采样率/声道以 dumpsys media.audio_flinger 的解码器/AudioTrack 为准。
                        player.audioFormat?.let { format ->
                            Diag.log(TAG, "audio format mime=${format.sampleMimeType ?: "?"} " +
                                "codecs=${format.codecs ?: "?"} rate=${format.sampleRate} " +
                                "ch=${format.channelCount} bitrate=${format.bitrate}")
                        }
                        Diag.log(TAG, "audio READY index=${player.currentMediaItemIndex} " +
                            "in ${System.currentTimeMillis() - itemStartedAtMs}ms")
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
                cancelPendingFlacRecovery("position discontinuity")
            }
            discontinuityCount++
            publishProgress()
        }
    }
}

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
