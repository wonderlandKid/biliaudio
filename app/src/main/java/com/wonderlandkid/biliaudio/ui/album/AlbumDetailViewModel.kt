package com.wonderlandkid.biliaudio.ui.album

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.impl.LocalAlbumImporter
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.CacheDownloadProgress
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import com.wonderlandkid.biliaudio.data.repository.LibraryArchiveRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.TrackTrim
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
    /** 播放器里正在播放的是否就是本专辑 */
    val isThisAlbumPlaying: Boolean = false,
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
    /** 正在批量写入本专辑的逐曲音量微调 */
    val isApplyingAlbumTrim: Boolean = false,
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
            // 只取详情页需要的三个字段并去重，避免播放进度每 250ms 触发详情页重组。
            playbackController.state
                .map { playback ->
                    PlaybackHighlight(
                        trackId = playback.currentTrack?.id,
                        isPlaying = playback.isPlaying,
                        isThisAlbumPlaying = playback.currentAlbumId == albumId && playback.isPlaying,
                    )
                }
                .distinctUntilChanged()
                .collect { highlight ->
                    _uiState.update {
                        it.copy(
                            currentTrackId = highlight.trackId,
                            isPlaying = highlight.isPlaying,
                            isThisAlbumPlaying = highlight.isThisAlbumPlaying,
                        )
                    }
                }
        }
    }

    private data class PlaybackHighlight(
        val trackId: Long?,
        val isPlaying: Boolean,
        val isThisAlbumPlaying: Boolean,
    )

    /** 播放全部（队列 = 该专辑全部分曲）。 */
    fun playAll() {
        playbackController.playAlbum(albumId)
    }

    /** 播放专辑内某一首。 */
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
                val hiResPages = cached.count { it.audioQualityId == StreamSelector.HI_RES_ID }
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
                withContext(NonCancellable) {
                    val summary = readCacheSummary(album, state.tracks)
                    _uiState.update {
                        it.copy(
                            isCaching = false,
                            isCancellingCache = false,
                            cacheProgress = null,
                            cacheRemainingSeconds = null,
                            cachedAudio = summary ?: it.cachedAudio,
                            message = message,
                        )
                    }
                }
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
                withContext(NonCancellable) {
                    val summary = readCacheSummary(album, state.tracks)
                    _uiState.update {
                        it.copy(isRemovingCache = false, cachedAudio = summary ?: it.cachedAudio, message = message)
                    }
                }
            }
        }
    }

    private suspend fun readCacheSummary(album: Album, tracks: List<Track>): CachedAlbumAudio? =
        withContext(Dispatchers.IO) {
            runCatching { audioCacheRepository.getCachedSummary(album, tracks) }.getOrNull()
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
        viewModelScope.launch {
            try {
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
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Diag.log("Album", "album info save failed album=$albumId", error)
                _uiState.update { it.copy(saveInfoError = "保存失败：${error.message ?: "未知错误"}") }
            } finally {
                _uiState.update { it.copy(isSavingInfo = false) }
            }
        }
    }

    fun dismissSaveInfoError() {
        _uiState.update { it.copy(saveInfoError = null) }
    }

    /** 刷新视频来源信息，保留音乐库中的专辑名与艺术家。 */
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

    fun refreshVideoInfo() {
        val album = _uiState.value.album ?: return
        if (_uiState.value.run { isRefreshing || isSavingInfo || isDeleting }) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                val info = biliRepository.previewVideo(album.bvid)
                val current = albumRepository.getAlbum(albumId) ?: error("专辑不存在")
                albumRepository.updateAlbum(
                    current.copy(
                        coverUrl = info.coverUrl,
                        durationMs = info.durationMs,
                        cid = info.pages.firstOrNull()?.cid ?: current.cid,
                        page = info.pages.firstOrNull()?.page ?: current.page,
                        pageCount = info.pages.size,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                _uiState.update { it.copy(isRefreshing = false, message = "视频信息已刷新") }
            } catch (throwable: Exception) {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        message = "刷新失败：${throwable.message ?: "未知错误"}",
                    )
                }
            }
        }
    }

    /** 更多菜单 → 删除专辑（确认弹窗由页面负责）。 */
    fun deleteAlbum() {
        if (_uiState.value.run { isDeleting || isCaching || isRemovingCache }) return
        _uiState.update { it.copy(isDeleting = true, deleteError = null) }
        viewModelScope.launch {
            try {
                _uiState.value.album?.takeUnless { it.isLocal }?.let { album ->
                    // remove(album) 会按元数据 albumId 删掉该专辑所有分 P 的缓存
                    audioCacheRepository.remove(album)
                }
                albumRepository.deleteAlbum(albumId)
                _uiState.update { it.copy(isDeleting = false, deleted = true) }
            } catch (cancellation: CancellationException) {
                _uiState.update { it.copy(isDeleting = false) }
                throw cancellation
            } catch (throwable: Exception) {
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        deleteError = "删除失败：${throwable.message ?: "未知错误"}",
                    )
                }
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
                val path = albumCoverRepository.saveAlbumCover(albumId, pick.bytes)
                    ?: throw IllegalStateException("封面保存失败（图片格式不支持或存储空间不足）")
                if (!albumRepository.updateAlbumCover(albumId, path)) {
                    albumCoverRepository.deleteAlbumCoverFile(path)
                    throw IllegalStateException("封面写入数据库失败")
                }
            }

            is CoverPick.NetEase -> {
                val bytes = albumCoverRepository.fetchCoverBytes(pick.candidate.fullUrl)
                    ?: throw IllegalStateException("封面下载失败，请检查网络后重试")
                val path = albumCoverRepository.saveAlbumCover(albumId, bytes)
                    ?: throw IllegalStateException("封面保存失败（图片格式不支持或存储空间不足）")
                if (!albumRepository.updateAlbumCover(albumId, path)) {
                    albumCoverRepository.deleteAlbumCoverFile(path)
                    throw IllegalStateException("封面写入数据库失败")
                }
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

    /** 把当前专辑所有现有曲目批量设为同一音量微调档位；未分割专辑写虚拟曲目键。 */
    fun applyAlbumTrackTrim(level: Int) {
        if (_uiState.value.isApplyingAlbumTrim) return
        _uiState.update { it.copy(isApplyingAlbumTrim = true) }
        viewModelScope.launch {
            try {
                val count = playbackController.setAlbumTrackTrim(albumId, level)
                val title = _uiState.value.album?.title.orEmpty()
                val label = TrackTrim.gainLabel(level)
                val message = if (_uiState.value.tracks.isEmpty()) {
                    if (count == 0) "这张专辑还没有可调音量微调的曲目" else "已将《$title》整张专辑的音量微调设为 $label"
                } else {
                    "已将《$title》的 $count 首曲目音量微调设为 $label"
                }
                _uiState.update { it.copy(isApplyingAlbumTrim = false, message = message) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Diag.log("Play", "album track trim failed album=$albumId type=${error.javaClass.simpleName}")
                _uiState.update {
                    it.copy(isApplyingAlbumTrim = false, message = "未能设置音量微调，请重试")
                }
            }
        }
    }

    /** Snackbar 展示过后清空一次性提示。 */
    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
