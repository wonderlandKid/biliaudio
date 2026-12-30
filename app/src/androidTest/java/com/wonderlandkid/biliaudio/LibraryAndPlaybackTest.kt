package com.wonderlandkid.biliaudio

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.data.db.AppDatabase
import com.wonderlandkid.biliaudio.data.db.PlaylistEntity
import com.wonderlandkid.biliaudio.data.db.PlaylistEntryEntity
import com.wonderlandkid.biliaudio.data.impl.AlbumRepositoryImpl
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.impl.ArchiveAlbumWrite
import com.wonderlandkid.biliaudio.data.impl.AudioCacheRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.PlaybackStatsRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.LyricsRepositoryImpl
import com.wonderlandkid.biliaudio.data.lyrics.readLocalLyricsFile
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.net.LyricsApiClient
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.AlbumImportRequest
import com.wonderlandkid.biliaudio.data.model.BiliPage
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.BiliVideoSearchItem
import com.wonderlandkid.biliaudio.data.model.ImportResult
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.data.model.SegmentSpec
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.player.AudioLabel
import com.wonderlandkid.biliaudio.player.DraftPlayback
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource
import com.wonderlandkid.biliaudio.player.PlaybackEngine
import com.wonderlandkid.biliaudio.player.PlaybackMode
import com.wonderlandkid.biliaudio.player.PlaybackSession
import com.wonderlandkid.biliaudio.player.QueueDatabase
import com.wonderlandkid.biliaudio.player.QueueCursor
import com.wonderlandkid.biliaudio.player.QueueRow
import com.wonderlandkid.biliaudio.player.QueueSessions
import com.wonderlandkid.biliaudio.player.QueueLoader
import com.wonderlandkid.biliaudio.player.QueueRequest
import com.wonderlandkid.biliaudio.player.PlaybackQueueBuilder
import com.wonderlandkid.biliaudio.player.PlaybackQueue
import com.wonderlandkid.biliaudio.player.loudness.Mode
import com.wonderlandkid.biliaudio.player.order
import com.wonderlandkid.biliaudio.data.impl.PlaylistRepositoryImpl
import com.wonderlandkid.biliaudio.data.impl.UserDataBackupRepositoryImpl
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryAndPlaybackTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val bili = object : BiliRepository {
        override suspend fun previewVideo(bvidOrUrl: String): BiliVideoInfo = error("unexpected metadata request")
        override suspend fun searchVideos(keyword: String, page: Int): List<BiliVideoSearchItem> = emptyList()
    }

    @Test fun coldStartSharesOneLibrarySnapshotAcrossTenQueues() = runBlocking {
        withDatabase { db ->
            val repo = AlbumRepositoryImpl(db, bili)
            val id = repo.saveAlbumWithTracks(album("BV1GJ411x7h7", 87), listOf(track("a")))
            val whole = repo.saveAlbumWithTracks(album("BV1GJ411x7h8", 88), emptyList())
            var reads = 0
            val counted = object : AlbumRepository by repo {
                override val songs = repo.songs.onStart { reads++ }
            }
            val loader = QueueLoader(counted, PlaylistRepositoryImpl(db, repo))
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val sessions = Room.inMemoryDatabaseBuilder(context, QueueDatabase::class.java).build()
            try {
                val cursor = QueueCursor(PlaybackSession(id, 1, 0, 0, 500), uid = "a")
                for (i in 1L..10L) {
                    val order = if (i == 4L) """["gone","album:$whole","a"]""" else """["a"]"""
                    sessions.queues().put(QueueRow("custom:$i", i, if (i == 4L) 11 else i,
                        Json.encodeToString(QueueCursor.serializer(), cursor), order))
                }
                val history = QueueSessions(context, scope, loader, sessions)
                val queue = checkNotNull(withContext(Dispatchers.Main) { history.load() })
                assertEquals(10, history.sessions.value.size)
                assertEquals("custom:4", queue.contextKey)
                assertEquals(listOf("album:$whole", "a"), queue.entries.map { it.track.uid })
                assertEquals(1, reads)
                loader.resolve(queue.contextKey, queue.order(), cursor)
                assertEquals(2, reads)
            } finally {
                scope.cancel()
                sessions.close()
            }
        }
    }

    @Test
    fun restoredQueueUsesLibraryOrderRatherThanRemainingTracks() = runBlocking {
        withDatabase { db ->
            val repo = AlbumRepositoryImpl(db, bili)
            val id = repo.saveAlbumWithTracks(album("BV1GJ411x7h7", 87), listOf(
                track("a").copy(endMs = 5000), track("b").copy(index = 1, startMs = 5000)))
            val loader = QueueLoader(repo, PlaylistRepositoryImpl(db, repo))
            val builder = PlaybackQueueBuilder((context.applicationContext as BiliAudioApp).container.normalization)
            fun modes(queue: PlaybackQueue) = builder.build(queue, 1, null).tickets.values.map { it.strategy }
            val songs = repo.songs.first()
            val full = checkNotNull(loader.load(QueueRequest.Songs("custom:test", songs, 0)))
            assertEquals(listOf(Mode.GROUP, Mode.GROUP), modes(full))
            val other = repo.saveAlbumWithTracks(album("BV1GJ411x7h8", 88), listOf(track("c")))
            repo.saveAlbumWithTracks(album("BV1GJ411x7h9", 89), listOf(track("unrelated")))
            val mixed = listOf(songs.last(), repo.songs.first().single { it.album.id == other })
            val subset = checkNotNull(loader.load(QueueRequest.Songs("custom:test", mixed, 0)))
            assertEquals(mapOf(id to listOf("a", "b"), other to listOf("c")), subset.albumOrder)
            assertEquals(listOf(Mode.TRACK, Mode.GROUP), modes(subset))
            assertEquals(subset.albumOrder, repo.trackOrders(setOf(id) + (-1000L..0L) + other))
            val cursor = QueueCursor(PlaybackSession(id, songs.first().track.id, 0, 0, 0, shuffle = true), structured = true)
            val partial = checkNotNull(loader.resolve(full.contextKey, full.order().take(1), cursor))
            assertEquals(listOf(Mode.TRACK), modes(partial))
            val restored = checkNotNull(loader.resolve(full.contextKey, full.order(), cursor))
            assertEquals(modes(full), modes(restored))
            assertEquals(listOf(Mode.TRACK, Mode.TRACK), modes(restored.copy(entries = restored.entries.reversed())))
        }
    }

    @Test
    fun replacementRollsBackOnTrackConflictAndKeepsRetainedPlaylistLinks() = runBlocking {
        withDatabase { db ->
            val repo = AlbumRepositoryImpl(db, bili)
            val retainedId = repo.saveAlbumWithTracks(album("BV1GJ411x7h7", 87), listOf(track("retained")))
            val removedId = repo.saveAlbumWithTracks(album("BV17x411w7KC", 88), listOf(track("removed")))
            val playlists = db.playlistDao()
            val playlistId = playlists.insertPlaylist(PlaylistEntity(name = "安静", createdAt = 1, updatedAt = 1))
            playlists.insertEntries(listOf(PlaylistEntryEntity(
                playlistId = playlistId, albumId = retainedId, trackUid = "retained", position = 0,
            )))
            val before = repo.albums.first()
            val retained = before.single { it.id == retainedId }
            val updated = ArchiveAlbumWrite(retained.copy(title = "恢复后"), listOf(track("imported")))
            val conflict = ArchiveAlbumWrite(album("BV1Q541167Qg", 89), listOf(track("retained")))

            assertTrue(runCatching { repo.commitArchive(listOf(updated, conflict), before) }.isFailure)
            assertEquals(before.associateBy { it.id }, repo.albums.first().associateBy { it.id })
            assertEquals("removed", repo.getTracks(removedId).single().uid)

            assertEquals(listOf(retainedId), repo.commitArchive(listOf(updated), before))
            assertEquals("恢复后", repo.getAlbum(retainedId)?.title)
            assertEquals("retained", repo.getTracks(retainedId).single().uid)
            assertEquals("retained", playlists.getEntries(playlistId).single().trackUid)
            assertEquals(listOf(retainedId), repo.albums.first().map { it.id })
        }
    }

    @Test
    fun unsplitHasNoTracksAndExplicitSameNameSegmentIsRetained() = runBlocking {
        withDatabase { db ->
            val importBili = object : BiliRepository {
                override suspend fun previewVideo(bvidOrUrl: String): BiliVideoInfo = BiliVideoInfo(
                    bvid = bvidOrUrl,
                    aid = 1L,
                    title = "专辑A",
                    coverUrl = "",
                    durationMs = 213_000L,
                    ownerName = "UP主",
                    pages = listOf(BiliPage(page = 1, cid = 1L, title = "P1", durationMs = 213_000L)),
                )
                override suspend fun searchVideos(keyword: String, page: Int): List<BiliVideoSearchItem> = emptyList()
            }
            val repo = AlbumRepositoryImpl(db, importBili)

            val unsplit = repo.importAlbum(AlbumImportRequest(bvidOrUrl = "BV1GJ411x7h7"))
            assertTrue(unsplit is ImportResult.Success)
            val unsplitSuccess = unsplit as ImportResult.Success
            assertEquals(0, unsplitSuccess.trackCount)
            assertTrue(repo.getTracks(unsplitSuccess.albumId).isEmpty())
            val album = checkNotNull(repo.getAlbum(unsplitSuccess.albumId))
            val playlists = PlaylistRepositoryImpl(db, repo)
            val whole = TrackWithAlbum(album.wholeAlbumTrack(), album)
            val id = playlists.savePlaylist(null, "整轨", listOf(whole, whole))
            val backups = UserDataBackupRepositoryImpl(db, repo)
            val json = backups.exportJson()
            playlists.deletePlaylist(id)
            assertEquals(1, backups.importJson(json).entriesRestored)
            val saved = checkNotNull(playlists.playlistWithTracks(playlists.playlists.first().single().id).first())
            assertEquals(whole.track.uid, saved.tracks.single().track.uid)

            val sameName = repo.importAlbum(
                AlbumImportRequest(
                    bvidOrUrl = "BV17x411w7KC",
                    segments = listOf(SegmentSpec(startMs = 0L, title = "专辑A")),
                ),
            )
            assertTrue(sameName is ImportResult.Success)
            val sameNameSuccess = sameName as ImportResult.Success
            assertEquals(1, sameNameSuccess.trackCount)
            val original = repo.getTracks(sameNameSuccess.albumId).single()
            val kept = AlbumRepositoryImpl(db, importBili).getTracks(sameNameSuccess.albumId).single()
            assertEquals("专辑A", kept.title)
            assertEquals(0L, kept.startMs)
            assertEquals(213_000L, kept.endMs)
            assertEquals(original.uid, kept.uid)
            assertTrue(kept.uid.isNotBlank())
        }
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun cachedFirstTrackPlaysWithAnUnresolvableLaterSource() = runBlocking {
        withDatabase { db ->
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val repository = AlbumRepositoryImpl(db, bili)
            val firstId = repository.saveAlbumWithTracks(album("BV1GJ411x7h7", 8877), listOf(track("resume")))
            val first = checkNotNull(repository.getAlbum(firstId))
            val later = album("BV17x411w7KC", 8878).copy(id = 222)
            val directory = isolatedDirectory()
            val nextSource = CompletableDeferred<Unit>()
            val third = album("BV1Test00003", 8879).copy(id = 333)
            val onlineFixture = File(directory, "online.wav").apply { writeBytes(silentWave()) }
            val resolver = object : MediaStreamResolver {
                override suspend fun resolve(
                    album: Album,
                    forceRefresh: Boolean,
                    forceStandardQuality: Boolean,
                ): ResolvedStreams {
                    if (album.cid == third.cid) nextSource.complete(Unit)
                    else if (album.cid != first.cid) throw IOException("fixture: later source is offline")
                    return ResolvedStreams(Uri.fromFile(onlineFixture).toString(), 30280, "192K", Long.MAX_VALUE, emptyMap())
                }
                override fun invalidate(albumId: Long) = Unit
            }
            val dir = File(directory, "audio_cache").apply { mkdirs() }
            val file = File(dir, "${first.bvid}_${first.cid}.m4a")
            val metadata = File(dir, "${first.bvid}_${first.cid}.properties")
            file.writeBytes(silentWave())
            metadata.outputStream().use { output ->
                Properties().apply { setProperty("albumId", first.id.toString()) }.store(output, null)
            }
            val sessions = Room.inMemoryDatabaseBuilder(context, QueueDatabase::class.java).build()
            val restored = repository.getTracks(first.id).single()
            val saved = QueueCursor(PlaybackSession(first.id, restored.id, 0, 0, 500, shuffle = true))
            val key = "album:${first.id}"
            sessions.queues().put(QueueRow(key, 1, 1, Json.encodeToString(QueueCursor.serializer(), saved), "[]"))
            val playlists = PlaylistRepositoryImpl(db, repository)
            // 冷恢复正常读取。只挂起首次播放的读取，确保第二次点击发生在准备阶段。
            var resumeGate = CompletableDeferred<Unit>()
            val controlledRepository = object : AlbumRepository by repository {
                var holdResume = false
                var albumReads = 0

                override suspend fun getAlbum(albumId: Long): Album? {
                    albumReads++
                    if (holdResume) resumeGate.await()
                    return repository.getAlbum(albumId)
                }
            }
            val engine = withContext(Dispatchers.Main) {
                PlaybackEngine(
                    context, scope, controlledRepository, playlists, resolver,
                    AudioCacheRepositoryImpl(cacheContext(directory), resolver), PlaybackStatsRepositoryImpl(db),
                    sessionDatabase = sessions,
                    normalization = (context.applicationContext as BiliAudioApp).container.normalization,
                    startService = { /* 测试引擎只使用临时库，不启动生产服务。 */ },
                )
            }
            try {
                withContext(Dispatchers.Main) {
                    engine.exoPlayer.setAudioAttributes(AudioAttributes.DEFAULT, false)
                    withTimeout(5_000) { engine.state.first { it.currentTrack?.uid == restored.uid } }
                    assertEquals(PlaybackMode.SHUFFLE, engine.state.value.playbackMode)
                    engine.cyclePlaybackMode()
                    withTimeout(5_000) {
                        while (Json.decodeFromString(QueueCursor.serializer(), sessions.queues().load().single().cursor).session.shuffle) delay(20)
                    }
                    assertEquals(0, engine.exoPlayer.mediaItemCount)
                    assertEquals(1, controlledRepository.albumReads)
                    controlledRepository.holdResume = true
                    engine.togglePlayPause()
                    assertTrue(engine.state.value.showPause)
                    engine.togglePlayPause()
                    assertTrue(!engine.state.value.isLoading)
                    assertTrue(!engine.state.value.playWhenReady)
                    assertEquals(0, engine.exoPlayer.mediaItemCount)
                    resumeGate.complete(Unit)
                    engine.seekToTrackPosition(750)
                    withTimeout(10_000) { engine.state.first { it.positionMs == 750L && !it.isLoading } }
                    assertEquals(PlaybackMode.SEQUENTIAL, engine.state.value.playbackMode)
                    assertTrue(!engine.exoPlayer.playWhenReady)
                    assertNull(db.trackStatsDao().getByUid(restored.uid))

                    // 暂停中跳转会短暂进入 BUFFERING，不能清空同一音源的标签。
                    val pcm = AudioLabel("PCM", 128)
                    withTimeout(5000) { engine.state.first { it.audioLabel == pcm } }
                    engine.seekToTrackPosition(2000)
                    assertEquals(pcm, engine.state.value.audioLabel)
                    engine.seekToTrackPosition(750)
                    assertEquals(pcm, engine.state.value.audioLabel)
                    withTimeout(5000) { engine.state.first { !it.isLoading && it.positionMs == 750L } }

                    // 草稿定位不能改写正式书签。退出后回到原曲和暂停位置。
                    engine.previewDraft(DraftPlayback("test", first, listOf(restored), 0, 2400, true, false))
                    withTimeout(5000) { engine.state.first { it.previewOwner == "test" && !it.isLoading } }
                    assertEquals(2400L, engine.state.value.positionMs)
                    engine.finishPreview("test", saved = false)
                    withTimeout(5000) { engine.state.first { it.previewOwner == null && !it.isLoading } }
                    assertEquals(750L, engine.state.value.positionMs)
                    assertTrue(!engine.exoPlayer.playWhenReady)

                    engine.playSongs(listOf(
                        TrackWithAlbum(track("first").copy(id = 111, albumId = first.id), first),
                        TrackWithAlbum(track("later").copy(id = 222, albumId = later.id), later),
                    ), 0)
                    withTimeout(15_000) {
                        while (!engine.exoPlayer.isPlaying || engine.exoPlayer.currentPosition < 100L) delay(50)
                    }
                    assertEquals(2, engine.exoPlayer.mediaItemCount)
                    assertEquals(0, engine.exoPlayer.currentMediaItemIndex)
                    assertEquals(PlaybackAudioSource.LOCAL, engine.state.value.audioSource)
                    val control = engine.outputTrim
                    val saved = control.state.value
                    try {
                        control.adjust(saved.output, -12)
                        withTimeout(2000) { while (engine.exoPlayer.volume != control.state.value.gain) delay(20) }
                        assertEquals(0.501187f, engine.exoPlayer.volume, 0.000001f)
                        control.adjust(saved.output, 0)
                        withTimeout(2000) { while (engine.exoPlayer.volume != 1f) delay(20) }
                    } finally {
                        control.adjust(saved.output, saved.step)
                    }
                    val ticket = engine.exoPlayer.currentMediaItem?.localConfiguration?.tag as
                        com.wonderlandkid.biliaudio.player.loudness.Ticket
                    assertEquals(false, ticket.plan?.collect)
                    engine.pause()
                    engine.exoPlayer.shuffleModeEnabled = true
                    val traversal = engine.exoPlayer.shuffleOrder
                    val position = engine.exoPlayer.currentPosition
                    engine.switchAudioSource(PlaybackAudioSource.ONLINE)
                    withTimeout(15_000) {
                        while (engine.state.value.audioSource != PlaybackAudioSource.ONLINE) delay(50)
                    }
                    assertEquals(0, engine.exoPlayer.currentMediaItemIndex)
                    assertTrue(kotlin.math.abs(engine.exoPlayer.currentPosition - position) < 400)
                    assertTrue(!engine.exoPlayer.playWhenReady)
                    assertTrue(engine.exoPlayer.shuffleModeEnabled)
                    assertEquals(traversal, engine.exoPlayer.shuffleOrder)
                    assertEquals(true, ticket.plan?.collect)
                    engine.switchAudioSource(PlaybackAudioSource.LOCAL)
                    withTimeout(15_000) {
                        while (engine.state.value.audioSource != PlaybackAudioSource.LOCAL) delay(50)
                    }
                    engine.switchSession(key)
                    withTimeout(5000) { engine.state.first { it.currentTrack?.uid == restored.uid } }
                    assertEquals(750L, engine.state.value.positionMs)
                    assertTrue(!engine.exoPlayer.playWhenReady)
                    assertEquals(2, engine.sessions.value.size)
                    val listId = playlists.createPlaylist("跨专辑")
                    val laterId = repository.saveAlbumWithTracks(later.copy(id = 0), listOf(track("later")))
                    val songs = repository.songs.first().sortedBy { it.album.id }
                    playlists.addSongs(listId, songs)
                    engine.playPlaylist(listId, songs, 0)
                    withTimeout(5000) { engine.sessions.first { rows -> rows.any { it.active && it.key == "playlist:$listId" } } }
                    val playlistKey = "playlist:$listId"
                    withTimeout(5000) { engine.state.first { it.queueKey == playlistKey && it.isPlaying } }
                    engine.pauseImmediately()
                    engine.seekToTrackPosition(1350)
                    suspend fun savedPlaylist() = sessions.queues().load().firstOrNull { it.source == playlistKey }
                        ?.let { Json.decodeFromString(QueueCursor.serializer(), it.cursor) }
                    withTimeout(5000) { while (savedPlaylist()?.session?.positionMs != 1350L) delay(20) }

                    // 暂停时先点专辑封面，再点仍显示的歌单曲目。迟到的专辑读取不能抢走播放权。
                    resumeGate = CompletableDeferred()
                    engine.switchSession(key)
                    assertTrue(engine.state.value.isLoading)
                    engine.jumpToQueueIndex(0)
                    resumeGate.complete(Unit)
                    withTimeout(5000) { engine.state.first { it.isPlaying } }
                    assertEquals(playlistKey, engine.state.value.queueKey)

                    // 重建同一歌单，直接播放无法加载的第二首。可见封面跟随选择，持久化保留第一首。
                    engine.playPlaylist(listId, songs, 1)
                    withTimeout(15_000) { engine.state.first { it.error != null } }
                    val selected = engine.sessions.value.single { it.active }
                    assertEquals("跨专辑", selected.title)
                    assertEquals(laterId, selected.entry.albumId)
                    assertEquals(songs.first().track.uid, savedPlaylist()?.uid)
                    engine.resumeSession(key)
                    withTimeout(5000) { engine.state.first { it.queueKey == key && it.isPlaying } }
                    assertTrue(engine.exoPlayer.playWhenReady)
                    assertEquals(3, engine.sessions.value.size)

                    // 已播完的专辑在暂停时浏览不重置完成标记，真正播放后才重新计进度。
                    engine.seekToTrackPosition(9800)
                    withTimeout(5000) { engine.sessions.first { rows -> rows.any { it.key == key && it.completed } } }
                    engine.switchSession(playlistKey)
                    withTimeout(5000) { engine.state.first { it.queueKey == playlistKey && !it.isLoading } }
                    assertEquals(songs.first().track.uid, engine.state.value.currentTrack?.uid)
                    engine.switchSession(key)
                    withTimeout(5000) { engine.state.first { it.queueKey == key && !it.isLoading } }
                    assertTrue(engine.sessions.value.single { it.active }.completed)
                    engine.play()
                    withTimeout(5000) { engine.sessions.first { rows -> rows.any { it.active && !it.completed } } }
                    // 整辑调序保留媒体项、暂停位置和书签顺序。
                    engine.playArtistAlbums("测试", songs.map { it.album })
                    val albumsKey = "discography:测试"
                    withTimeout(5000) { engine.state.first { it.queueKey == albumsKey && it.isPlaying } }
                    engine.pause()
                    withTimeout(5000) { engine.state.first { !it.isPlaying } }
                    engine.seekToTrackPosition(1250)
                    val item = engine.exoPlayer.currentMediaItem
                    engine.editQueue(engine.state.value.queue, engine.state.value.queue.reversed())
                    assertEquals(item, engine.exoPlayer.currentMediaItem)
                    assertEquals(1, engine.exoPlayer.currentMediaItemIndex)
                    assertEquals(1250L, engine.exoPlayer.currentPosition)
                    engine.switchSession(key)
                    withTimeout(5000) { engine.state.first { it.queueKey == key && !it.isLoading } }
                    engine.switchSession(albumsKey)
                    val resumed = withTimeout(5000) { engine.state.first { it.queueKey == albumsKey && !it.isLoading } }
                    assertEquals(listOf(laterId, firstId), resumed.queue.map { it.albumId })
                    assertEquals(1, resumed.currentIndex)
                    assertEquals(1250L, resumed.positionMs)

                    val single = songs.take(1)
                    assertTrue(engine.addMusic(albumsKey, "", single, next = false))
                    assertTrue(engine.addMusic(albumsKey, "", single, next = true))
                    val pending = engine.state.value.queue
                    assertEquals(4, pending.distinctBy { it.itemId }.size)
                    assertTrue(pending[2].priority)
                    engine.next()
                    assertEquals(pending[2].itemId, engine.state.value.currentEntry?.itemId)
                    engine.next()
                    val clean = withTimeout(5000) { engine.state.first { it.queue.size == 3 && !it.isLoading } }
                    assertEquals(pending.last().itemId, clean.currentEntry?.itemId)
                    assertTrue(!clean.playWhenReady)
                    engine.renameQueue(albumsKey, "我的顺序")
                    engine.seekToTrackPosition(2333)
                    assertTrue(engine.addMusic(null, "收藏", single, next = false))
                    assertEquals(albumsKey, engine.state.value.queueKey)
                    val created = engine.sessions.value.single { it.title == "收藏" }
                    assertTrue(engine.addMusic(created.key, "", single, next = false))
                    engine.switchSession(created.key)
                    withTimeout(5000) { engine.state.first { it.queueKey == created.key && !it.isLoading } }
                    assertEquals(2, engine.state.value.queue.size)
                    engine.switchSession(albumsKey)
                    val back = withTimeout(5000) { engine.state.first { it.queueKey == albumsKey && !it.isLoading } }
                    assertEquals(2333L, back.positionMs)
                    assertEquals(2, back.currentIndex)
                    assertEquals("我的顺序", engine.sessions.value.single { it.active }.title)
                    engine.clearOtherSessions(created.key)
                    assertTrue(engine.sessions.value.size > 1)
                    engine.clearOtherSessions(albumsKey)
                    assertEquals(albumsKey, engine.sessions.value.single().key)
                    assertEquals(back.queue, engine.state.value.queue)
                    assertEquals(2333L, engine.state.value.positionMs)

                    // 缓存曲目自然结束前应已解析下一来源，预读不能提前切换标识。
                    engine.playSongs(listOf(songs.first(), TrackWithAlbum(track("third").copy(id = 333, albumId = third.id), third)), 0)
                    withTimeout(5000) {
                        engine.state.first { it.isPlaying && it.currentIndex == 0 && it.audioSource == PlaybackAudioSource.LOCAL && it.audioLabel == AudioLabel("PCM", 128) }
                        nextSource.await()
                    }
                    assertEquals(0, engine.exoPlayer.currentMediaItemIndex)
                    var rebuffered = false
                    engine.exoPlayer.addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_BUFFERING) rebuffered = true
                        }
                    })
                    withTimeout(15000) {
                        engine.state.first { it.isPlaying && it.currentIndex == 1 && it.audioSource == PlaybackAudioSource.ONLINE && it.audioLabel == AudioLabel("PCM", 128) }
                    }
                    assertTrue(!rebuffered)
                    Unit
                }
            } finally {
                withContext(Dispatchers.Main) {
                    engine.pause()
                    scope.cancel()
                    engine.exoPlayer.release()
                    sessions.close()
                }
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun clearWaitsForDownloadAndSurfacesDeletionFailure() = runBlocking {
        val directory = isolatedDirectory()
        val resolverStarted = CompletableDeferred<Unit>()
        val resolver = object : MediaStreamResolver {
            override suspend fun resolve(
                album: Album,
                forceRefresh: Boolean,
                forceStandardQuality: Boolean,
            ): ResolvedStreams {
                resolverStarted.complete(Unit)
                awaitCancellation()
            }
            override fun invalidate(albumId: Long) = Unit
        }
        val cache = AudioCacheRepositoryImpl(cacheContext(directory), resolver)
        try {
            withTimeout(5_000) {
                val download = launch { cache.cache(album("BV1GJ411x7h7", 8877), emptyList()) }
                resolverStarted.await()
                val clear = async(start = CoroutineStart.UNDISPATCHED) { cache.clearAll() }
                try {
                    assertNull(withTimeoutOrNull(400) {
                        clear.await()
                        true
                    })
                } finally {
                    download.cancelAndJoin()
                }
                clear.await()
            }
            val undeletable = File(directory, "audio_cache/opaque")
            assertTrue(undeletable.mkdir())
            File(undeletable, "child").writeText("keeps the directory nonempty")
            assertTrue(runCatching { cache.clearAll() }.exceptionOrNull() is IOException)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun isolatedDirectory(): File =
        java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "audio-regression-").toFile()

    private fun cacheContext(directory: File): Context = object : ContextWrapper(context) {
        override fun getFilesDir(): File = directory
    }

    @Test
    fun localLyricsRemainAvailableAfterTheOriginalFileIsRemoved() = runBlocking {
        val file = File.createTempFile("imported-lyric-", ".lrc", context.cacheDir)
        try {
            val raw = "[00:01.00]第一句"
            file.writeText(raw)
            val imported = readLocalLyricsFile(context.contentResolver, Uri.fromFile(file), "01.lrc")
            withDatabase { db ->
                val repo = LyricsRepositoryImpl(db, LyricsApiClient())
                repo.save("track", imported.raw, LyricSourceType.LOCAL_FILE, imported.name, 120L, isManual = true)
                assertTrue(file.delete())
                repo.save("track", "online", LyricSourceType.ONLINE, "候选", isManual = false)
                repo.suppress("track")
                val stored = repo.save("track", "online", LyricSourceType.ONLINE, "候选", isManual = true)
                assertEquals(false, stored.suppressed)
                repo.suppress("track")
                repo.restore("track")
                assertEquals(false, repo.getStored("track")?.suppressed)
                assertEquals(raw, repo.getStored("track")?.rawLyrics)
                assertEquals(120L, repo.getStored("track")?.delayMs)
                assertEquals("01.lrc", repo.localLyrics.first().single().sourceName)

                repo.removeLocal("track")
                assertTrue(repo.localLyrics.first().isEmpty())
                assertEquals(null, repo.getStored("track"))
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun albumLyricsImportPreservesOffsetsAndLeavesSkippedTracksUntouched() = runBlocking {
        withDatabase { db ->
            val repo = LyricsRepositoryImpl(db, LyricsApiClient())
            repo.save("first", "original", LyricSourceType.ONLINE, "旧歌词", 120L, isManual = true)
            repo.save("skipped", "keep", LyricSourceType.LOCAL_FILE, "保留.lrc", isManual = true)
            repo.importLocal(listOf(
                LocalLyricsImport("first", "[00:01.00]第一首", "01.lrc"),
                LocalLyricsImport("last", "[00:01.00]最后一首", "03.lrc"),
            ))

            assertEquals(120L, repo.getStored("first")?.delayMs)
            assertEquals("01.lrc", repo.getStored("first")?.sourceName)
            assertEquals("keep", repo.getStored("skipped")?.rawLyrics)
            assertEquals(LyricSourceType.LOCAL_FILE, repo.getStored("last")?.sourceType)
        }
    }

    private suspend fun withDatabase(test: suspend (AppDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            test(db)
        } finally {
            db.close()
        }
    }

    private fun album(bvid: String, cid: Long) =
        Album(bvid = bvid, cid = cid, title = bvid, artist = "测试", coverUrl = "", durationMs = 10_000)

    private fun track(uid: String) =
        Track(uid = uid, albumId = 0, index = 0, title = uid, startMs = 0, endMs = 10_000)

    private fun silentWave(): ByteArray {
        val sampleRate = 8_000
        val dataSize = sampleRate * 2 * 10
        return ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVEfmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }.array()
    }
}
