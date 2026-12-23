package com.wonderlandkid.biliaudio.ui.album

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.repository.LocalAlbumImporter
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.CacheDownloadProgress
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import com.wonderlandkid.biliaudio.data.repository.LibraryArchiveRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.QueueSummary
import com.wonderlandkid.biliaudio.player.highlights
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** 专辑详情 UI 状态。 */
data class AlbumDetailUiState(
    val isLoading: Boolean = true,
    val album: Album? = null,
    val tracks: List<Track> = emptyList(),
    /** 当前播放曲目（用于高亮） */
    val currentTrackId: Long? = null,
    val isPlaying: Boolean = false,
    /** 当前播放队列是本专辑且正在播放（歌单含本专辑曲目不算） */
    val isThisAlbumPlaying: Boolean = false,
    /** 本专辑未完成会话的展示摘要；为空表示不显示继续播放入口 */
    val resumableSession: AlbumResumeInfo? = null,
    val isRefreshing: Boolean = false,
    val isRestoringLocalAccess: Boolean = false,
    val isSavingInfo: Boolean = false,
    val saveInfoError: String? = null,
    val isDeleting: Boolean = false,
    val deleteError: String? = null,
    /** 正在导出专辑文件（菜单项置灰 + 顶栏进度） */
    val isExporting: Boolean = false,
    /** 正在保存/应用新的自定义封面 */
    val isApplyingCover: Boolean = false,
    /** 本专辑已缓存的音频分 P 汇总（cids 为空 = 未缓存） */
    val cachedAudio: CachedAlbumAudio = CachedAlbumAudio(albumId = 0L, bvid = ""),
    /** 本专辑音频共需要缓存多少个分 P（多 P = 分 P 数；单视频 = 1） */
    val cacheTotalPages: Int = 0,
    /** 正在下载缓存 */
    val isCaching: Boolean = false,
    val isCancellingCache: Boolean = false,
    val isRemovingCache: Boolean = false,
    val cacheIsUpgrade: Boolean = false,
    val cacheProgress: CacheDownloadProgress? = null,
    val cacheRemainingSeconds: Long? = null,
    /** 删除成功后由页面收口返回上一页 */
    val deleted: Boolean = false,
    /** 一次性提示（Snackbar） */
    val message: String? = null,
)

/** 专辑未完成会话的展示摘要，进度仅在非活动会话时展示以避免随播放 tick 重组。 */
data class AlbumResumeInfo(
    val key: String,
    val trackTitle: String,
    val positionMs: Long?,
    val active: Boolean,
)

private data class AlbumPlaybackSnapshot(
    val currentTrackId: Long?,
    val isPlaying: Boolean,
    val isThisAlbumPlaying: Boolean,
    val resumableSession: AlbumResumeInfo?,
)

/**
 * 专辑详情 ViewModel：订阅 [AlbumRepository.albumWithTracks] 实时数据，并桥接播放状态。
 */
class AlbumDetailViewModel(
    private val albumId: Long,
    private val albumRepository: AlbumRepository,
    private val biliRepository: BiliRepository,
    private val playbackController: PlaybackController,
    private val libraryArchiveRepository: LibraryArchiveRepository,
    /** 应用级 Context，仅用于读写用户通过 SAF 选择的文件 */
    private val appContext: Context,
    private val albumCoverRepository: AlbumCoverRepository,
    private val audioCacheRepository: AudioCacheRepository,
    private val localAlbumImporter: LocalAlbumImporter,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AlbumDetailUiState())
    val uiState: StateFlow<AlbumDetailUiState> = _uiState.asStateFlow()
    private var cacheJob: Job? = null

    init {
        observeAlbum()
        observePlayback()
    }

    private fun observeAlbum() {
        viewModelScope.launch {
            albumRepository.albumWithTracks(albumId)
                .catch { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            message = "加载专辑失败：${throwable.message ?: "未知错误"}",
                        )
                    }
                }
                .collect { albumWithTracks ->
                    val album = albumWithTracks?.album
                    val tracks = albumWithTracks?.tracks.orEmpty().sortedBy { track -> track.startMs }
                    // 先展示专辑/曲目，缓存文件检查（磁盘 IO）放到 IO 线程异步补状态，
                    // 避免刚进入详情页时在主线程做文件系统操作。
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            album = album,
                            tracks = tracks,
                            cacheTotalPages = album?.let { totalCachePages(it, tracks) } ?: 0,
                        )
                    }
                    if (album != null && !album.isLocal) {
                        val cachedAudio = withContext(Dispatchers.IO) {
                            audioCacheRepository.getCachedSummary(album, tracks)
                        }
                        _uiState.update { state ->
                            // 专辑可能在 IO 期间被删除/切换，避免把旧缓存状态写到新专辑上
                            if (state.album?.id == album.id) {
                                state.copy(cachedAudio = cachedAudio)
                            } else {
                                state
                            }
                        }
                    }
                }
        }
    }

    private fun observePlayback() {
        viewModelScope.launch {
            // 只取详情页需要的字段并去重，避免播放进度每 250ms 触发详情页重组。
            combine(
                playbackController.state.highlights(),
                playbackController.sessions
                    .map { sessions -> sessions.albumSessionProjection(albumId) }
                    .distinctUntilChanged(),
            ) { highlight, sessionProjection ->
                AlbumPlaybackSnapshot(
                    currentTrackId = highlight.trackId,
                    isPlaying = highlight.isPlaying,
                    // 歌单可能包含本专辑曲目，只有真正激活本专辑会话才算本专辑在播。
                    isThisAlbumPlaying = highlight.isPlaying && sessionProjection.activeAlbum,
                    resumableSession = sessionProjection.resumable,
                )
            }.collect { snapshot ->
                _uiState.update {
                    it.copy(
                        currentTrackId = snapshot.currentTrackId,
                        isPlaying = snapshot.isPlaying,
                        isThisAlbumPlaying = snapshot.isThisAlbumPlaying,
                        resumableSession = snapshot.resumableSession,
                    )
                }
            }
        }
    }

    /** 从头播放整张专辑（队列 = 该专辑全部分曲）。 */
    fun playAll() {
        playbackController.playAlbum(albumId)
    }

    /** 继续本专辑未完成的会话（按专辑会话身份强制播放，不误用包含本专辑曲目的歌单会话）。 */
    fun resumePlayback() {
        val session = _uiState.value.resumableSession ?: return
        playbackController.resumeSession(session.key)
    }

    /** 播放专辑内某一首：明确点歌从 0ms 开始，不复用会话进度。 */
    fun playTrack(trackId: Long) {
        playbackController.playTrack(albumId, trackId)
    }

    fun cacheAudio(upgradeToHiRes: Boolean = false) {
        val state = _uiState.value
        val album = state.album ?: return
        if (state.isCaching || state.isRemovingCache || state.isDeleting) return

        _uiState.update { it.copy(isCaching = true, cacheIsUpgrade = upgradeToHiRes) }
        cacheJob = viewModelScope.launch {
            var message = "已取消缓存，已完成的分 P 已保留"
            var currentPage = 0
            var startedAt = 0L
            var lastUpdate = 0L
            try {
                val cached = audioCacheRepository.cache(album, state.tracks, upgradeToHiRes) { progress ->
                    val now = SystemClock.elapsedRealtime()
                    if (progress.pageIndex != currentPage || progress.downloadedBytes == 0L) {
                        currentPage = progress.pageIndex
                        startedAt = now
                    } else if (now - lastUpdate < 350L && progress.downloadedBytes != progress.totalBytes) {
                        return@cache
                    }
                    lastUpdate = now
                    val seconds = estimateRemainingSeconds(progress, now - startedAt)
                    _uiState.update { it.copy(cacheProgress = progress, cacheRemainingSeconds = seconds) }
                }
                val hiResPages = cached.count { it.isHiRes }
                message = when {
                    upgradeToHiRes && hiResPages == 0 -> "此 BV 未返回 Hi-Res 音轨，可能是视频或账号权限不支持。原缓存已保留"
                    hiResPages > 0 -> "已缓存 ${cached.size}/${state.cacheTotalPages} 个分 P，其中 $hiResPages 个为 Hi-Res"
                    cached.size >= state.cacheTotalPages -> "已缓存整张专辑音频"
                    else -> "已缓存 ${cached.size}/${state.cacheTotalPages} 个分 P"
                }
            } catch (cancellation: CancellationException) {
                Diag.log("AudioCache", "cancelled album=$albumId")
                throw cancellation
            } catch (error: Exception) {
                message = "缓存失败：${error.message ?: "未知错误"}"
            } finally {
                finishCacheMutation(album, state.tracks, message)
            }
        }
    }

    fun cancelAudioCache() {
        val job = cacheJob?.takeIf { it.isActive } ?: return
        _uiState.update { it.copy(isCancellingCache = true) }
        job.cancel()
    }

    fun removeAudioCache() {
        val state = _uiState.value
        val album = state.album ?: return
        if (state.isCaching || state.isRemovingCache || state.isDeleting) return
        _uiState.update { it.copy(isRemovingCache = true) }
        viewModelScope.launch {
            var message = "已删除专辑音频缓存"
            try {
                audioCacheRepository.remove(album)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                message = "删除缓存失败：${error.message ?: "未知错误"}"
            } finally {
                finishCacheMutation(album, state.tracks, message)
            }
        }
    }

    // 缓存与删除互斥，取消时仍要展示已完成的分 P。
    private suspend fun finishCacheMutation(album: Album, tracks: List<Track>, message: String) {
        withContext(NonCancellable) {
            val summary = withContext(Dispatchers.IO) {
                runCatching { audioCacheRepository.getCachedSummary(album, tracks) }.getOrNull()
            }
            _uiState.update {
                it.copy(
                    isCaching = false,
                    isRemovingCache = false,
                    isCancellingCache = false,
                    cacheProgress = null,
                    cacheRemainingSeconds = null,
                    cachedAudio = summary ?: it.cachedAudio,
                    message = message,
                )
            }
        }
    }

    private fun estimateRemainingSeconds(progress: CacheDownloadProgress, elapsedMs: Long): Long? {
        val total = progress.totalBytes ?: return null
        val downloaded = progress.downloadedBytes
        if (elapsedMs < 1_000L || downloaded <= 0L || downloaded >= total) return null
        return ((total - downloaded).toDouble() / downloaded * elapsedMs / 1_000).toLong().coerceAtLeast(1L)
    }

    fun saveAlbumInfo(title: String, artist: String, onSaved: () -> Unit) {
        if (title.isBlank() || _uiState.value.run { isSavingInfo || isRefreshing || isDeleting }) return
        _uiState.update { it.copy(isSavingInfo = true, saveInfoError = null) }
        launchStateTask(
            onError = { error ->
                Diag.log("Album", "album info save failed album=$albumId", error)
                _uiState.update { it.copy(saveInfoError = "保存失败：${error.message ?: "未知错误"}") }
            },
            onFinished = { it.copy(isSavingInfo = false) },
        ) {
            val savedTitle = title.trim()
            val savedArtist = artist.trim()
            check(albumRepository.updateAlbumInfo(albumId, savedTitle, savedArtist)) { "专辑不存在" }
            val refresh = runCatching { playbackController.updateQueuedAlbumInfo(albumId, savedTitle, savedArtist) }
            refresh.onFailure { Diag.log("Album", "queue metadata update failed album=$albumId", it) }
            Diag.log("Album", "album info saved album=$albumId")
            val message = if (refresh.isSuccess) "专辑信息已保存"
            else "专辑信息已保存，重新播放专辑后更新播放页与通知"
            _uiState.update { it.copy(message = message) }
            onSaved()
        }
    }

    fun dismissSaveInfoError() {
        _uiState.update { it.copy(saveInfoError = null) }
    }

    fun restoreLocalAccess(uri: Uri) {
        val state = _uiState.value
        if (state.album?.isLocal != true || state.isRestoringLocalAccess || state.isDeleting) return
        _uiState.update { it.copy(isRestoringLocalAccess = true, message = null) }
        viewModelScope.launch {
            val message = try {
                localAlbumImporter.restoreFolderAccess(albumId, uri)
                "已恢复文件夹授权，可以重试播放"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Diag.log("Import", "local album access failed id=$albumId type=${error.javaClass.simpleName}")
                when (error) {
                    is IllegalArgumentException -> error.message ?: "请选择这张专辑原来的文件夹"
                    is SecurityException -> "无法获得读取权限，请重新选择原文件夹"
                    else -> "无法重新读取原文件夹，请检查文件是否仍在原处"
                }
            } finally {
                _uiState.update { it.copy(isRestoringLocalAccess = false) }
            }
            _uiState.update { it.copy(message = message) }
        }
    }

    /** 刷新视频来源信息，保留音乐库中的专辑名与艺术家。 */
    fun refreshVideoInfo() {
        val state = _uiState.value
        val album = state.album ?: return
        if (state.isRefreshing || state.isSavingInfo || state.isDeleting) return
        launchStateTask(
            onError = { throwable ->
                _uiState.update { it.copy(message = "刷新失败：${throwable.message ?: "未知错误"}") }
            },
            onFinished = { it.copy(isRefreshing = false) },
        ) {
            _uiState.update { it.copy(isRefreshing = true) }
            val info = biliRepository.previewVideo(album.bvid)
            val current = albumRepository.getAlbum(albumId) ?: error("专辑不存在")
            val tracks = albumRepository.getTracks(albumId)
            albumRepository.updateAlbum(refreshedAlbum(current, info, tracks))
            _uiState.update { it.copy(message = "视频信息已刷新") }
        }
    }

    /** 更多菜单 → 删除专辑（确认弹窗由页面负责）。 */
    fun deleteAlbum() {
        if (_uiState.value.run { isDeleting || isCaching || isRemovingCache }) return
        _uiState.update { it.copy(isDeleting = true, deleteError = null) }
        launchStateTask(
            onError = { throwable ->
                _uiState.update { it.copy(deleteError = "删除失败：${throwable.message ?: "未知错误"}") }
            },
            onFinished = { it.copy(isDeleting = false) },
        ) {
            _uiState.value.album?.takeUnless { it.isLocal }?.let { album ->
                // remove(album) 会按元数据 albumId 删掉该专辑所有分 P 的缓存
                audioCacheRepository.remove(album)
            }
            albumRepository.deleteAlbum(albumId)
            _uiState.update { it.copy(isDeleting = false, deleted = true) }
        }
    }

    private fun launchStateTask(
        onError: (Exception) -> Unit,
        onFinished: (AlbumDetailUiState) -> AlbumDetailUiState,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                onError(error)
            } finally {
                _uiState.update(onFinished)
            }
        }
    }

    fun dismissDeleteError() {
        _uiState.update { it.copy(deleteError = null) }
    }

    // ------------------------------------------------------------------
    // 自定义封面
    // ------------------------------------------------------------------

    /**
     * 应用用户选择的封面（相册本地图片 / 网易云在线封面 / 恢复 B 站原始封面）。
     *
     * - 文件保存、下载、写库都在 IO 线程执行；
     * - 成功后 Room Flow 会自动刷新页面封面，UI 无需手动改状态；
     * - 结果通过一次性 [AlbumDetailUiState.message] 走 Snackbar。
     */
    fun applyCover(albumId: Long, pick: CoverPick) {
        if (_uiState.value.isApplyingCover) return
        // 恢复 B 站封面时用于删除旧的本地封面文件
        val oldLocalPath = _uiState.value.album?.coverLocalPath
        viewModelScope.launch {
            _uiState.update { it.copy(isApplyingCover = true) }
            val errorMessage = try {
                withContext(Dispatchers.IO) { applyCoverInternal(albumId, oldLocalPath, pick) }
                null
            } catch (ce: CancellationException) {
                throw ce
            } catch (throwable: Throwable) {
                throwable.message?.takeIf { it.isNotBlank() } ?: "未知错误"
            }
            _uiState.update {
                it.copy(
                    isApplyingCover = false,
                    message = errorMessage?.let { reason -> "封面更新失败：$reason" } ?: "封面已更新",
                )
            }
        }
    }

    /** 真正执行封面保存/写库；失败抛异常，message 为可直接展示的中文提示。 */
    private suspend fun applyCoverInternal(albumId: Long, oldLocalPath: String?, pick: CoverPick) {
        when (pick) {
            is CoverPick.LocalImage -> {
                if (pick.bytes.isEmpty()) throw IllegalStateException("读取到的图片为空")
                applyCoverBytes(albumId, pick.bytes)
            }

            is CoverPick.NetEase -> {
                val bytes = albumCoverRepository.fetchCoverBytes(pick.candidate.fullUrl)
                    ?: throw IllegalStateException("封面下载失败，请检查网络后重试")
                applyCoverBytes(albumId, bytes)
            }

            CoverPick.RestoreBilibili -> {
                if (!albumRepository.updateAlbumCover(albumId, null)) {
                    throw IllegalStateException("恢复 B 站封面失败")
                }
                // 写库成功后再删旧文件，避免旧封面丢失但数据库还没恢复
                albumCoverRepository.deleteAlbumCoverFile(oldLocalPath)
            }
        }
    }

    private suspend fun applyCoverBytes(albumId: Long, bytes: ByteArray) {
        val path = albumCoverRepository.saveAlbumCover(albumId, bytes)
            ?: throw IllegalStateException("封面保存失败（图片格式不支持或存储空间不足）")
        if (!albumRepository.updateAlbumCover(albumId, path)) {
            albumCoverRepository.deleteAlbumCoverFile(path)
            throw IllegalStateException("封面写入数据库失败")
        }
    }

    /**
     * 封面大图模式 → 保存封面到用户通过 SAF 选择的文件。
     *
     * 优先读用户自定义封面的本地文件；没有自定义封面时下载 B 站封面。
     * 读文件/下载/写目标文件都在 IO 线程，结果走一次性 Snackbar。
     */
    fun saveCoverTo(uri: android.net.Uri) {
        val album = _uiState.value.album ?: return
        viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val bytes = album.coverLocalPath
                        ?.let { path -> File(path).takeIf { it.isFile }?.readBytes() }
                        ?: album.coverUrl
                            .takeIf { it.isNotBlank() }
                            ?.let { cover ->
                                if (album.isLocal) {
                                    appContext.contentResolver.openInputStream(Uri.parse(cover))?.use { it.readBytes() }
                                } else {
                                    albumCoverRepository.fetchCoverBytes(cover)
                                }
                            }
                        ?: throw IllegalStateException("没有可保存的封面")
                    val output = appContext.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("无法打开目标文件")
                    output.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                }
                "封面已保存"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                "保存封面失败：${t.message?.takeIf { it.isNotBlank() } ?: "未知错误"}"
            }
            _uiState.update { it.copy(message = message) }
        }
    }

    /**
     * 更多菜单 → 导出专辑文件：把单专辑 JSON 写入系统文件选择器（SAF）返回的 [uri]。
     *
     * 读库 / 序列化 / 写文件都在 IO 线程完成；结果通过一次性 [AlbumDetailUiState.message]
     * 走现有 Snackbar 通道提示。
     */
    fun exportAlbumTo(uri: Uri) {
        if (_uiState.value.isExporting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val resultMessage = try {
                withContext(Dispatchers.IO) {
                    // 1) 生成单专辑归档 JSON（专辑不存在返回 null）
                    val json = libraryArchiveRepository.exportAlbumJson(albumId)
                        ?: return@withContext "导出失败：专辑不存在"
                    // 2) 写入用户选中的文件（UTF-8）
                    val output = appContext.contentResolver.openOutputStream(uri)
                        ?: return@withContext "导出失败：无法写入所选文件"
                    output.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    }
                    "已导出专辑文件"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (security: SecurityException) {
                "导出失败：没有文件写入权限"
            } catch (io: IOException) {
                "导出失败：无法写入所选文件（存储空间不足或没有权限）"
            } catch (throwable: Throwable) {
                "导出失败：${throwable.message?.takeIf { it.isNotBlank() } ?: "写入文件时出错"}"
            }
            _uiState.update { it.copy(isExporting = false, message = resultMessage) }
        }
    }

    /** 该专辑需要缓存的分 P 数：曲目有独立 sourceCid 时按 cid 去重，否则为专辑本身 1 个分 P。 */
    private fun totalCachePages(album: Album, tracks: List<Track>): Int {
        if (album.isLocal) return 0
        val distinctCids = tracks
            .map { track -> if (track.sourceCid > 0L) track.sourceCid else album.cid }
            .filter { cid -> cid > 0L }
            .distinct()
        return distinctCids.size.coerceAtLeast(1)
    }

    /** Snackbar 展示过后清空一次性提示。 */
    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

internal data class AlbumSessionProjection(
    val resumable: AlbumResumeInfo?,
    val activeAlbum: Boolean,
)

/**
 * 只按专辑会话 key 与 isAlbum 匹配，不能用 entry.albumId 或标题：
 * 跨专辑歌单会话可能含本专辑曲目，但队列身份仍属于歌单。
 */
internal fun List<QueueSummary>.albumSessionProjection(albumId: Long): AlbumSessionProjection {
    val key = "album:$albumId"
    val ownSession = firstOrNull { it.key == key }
    val resumable = ownSession?.takeUnless { it.completed }?.let { session ->
        AlbumResumeInfo(
            key = session.key,
            trackTitle = session.entry.track.title,
            // 活动会话的位置随播放变化，界面不展示其时间，避免进度 tick 驱动详情页重组。
            positionMs = if (session.active) null else session.positionMs.coerceAtLeast(0L),
            active = session.active,
        )
    }
    return AlbumSessionProjection(
        resumable = resumable,
        activeAlbum = ownSession?.active == true,
    )
}

/** 刷新视频信息：保留当前分 P 与 cid，缺失或换源直接拒绝；多 P 专辑保留累计时长。 */
internal fun refreshedAlbum(current: Album, info: BiliVideoInfo, tracks: List<Track>): Album {
    val page = info.pages.firstOrNull { it.page == current.page }
        ?: throw IllegalStateException("视频缺少第 ${current.page} 个分 P，可能已失效")
    if (current.cid <= 0L || page.cid <= 0L) {
        throw IllegalStateException("视频缺少可用的分 P 信息，无法刷新")
    }
    if (page.cid != current.cid) {
        throw IllegalStateException("视频音源已变化，请重新导入")
    }
    val durationMs = if (tracks.any { it.hasOwnSource }) {
        current.durationMs
    } else {
        val pageDuration = page.durationMs.takeIf { it > 0L }
            ?: info.durationMs.takeIf { info.pages.size == 1 && it > 0L }
            ?: throw IllegalStateException("视频时长异常，无法刷新")
        if (tracks.any { it.endMs > pageDuration }) {
            throw IllegalStateException("视频时长不足以覆盖现有曲目，请重新分割后再刷新")
        }
        pageDuration
    }
    return current.copy(
        coverUrl = info.coverUrl,
        pageCount = info.pages.size,
        durationMs = durationMs,
    )
}
