package com.wonderlandkid.biliaudio.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.wonderlandkid.biliaudio.BiliAudioApp
import com.wonderlandkid.biliaudio.MainActivity
import com.wonderlandkid.biliaudio.R
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsController
import com.wonderlandkid.biliaudio.util.Diag

/**
 * 后台播放服务（Media3 MediaSessionService）。
 *
 * - 复用 [PlaybackEngine] 的**同一个 ExoPlayer** 构建 MediaSession（不额外创建播放器）；
 * - 播放时由媒体通知管理器自动前台化，提供媒体通知 / 锁屏 / 蓝牙控制；
 * - 通知栏使用 MediaItem 的元数据，封面由带 Referer 的 [DataSourceBitmapLoader] 加载。
 *
 * 服务启动方式：播放引擎在开始播放时调用 [ensureStarted]（`ContextCompat.startForegroundService`），
 * 不阻塞 UI；离开 App 后由系统继续持有前台服务。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        private const val TAG = "PlaybackService"
        /** 维测日志 tag（后台播放链）。 */
        private const val DIAG_TAG = "Service"
        private const val NOTIFICATION_CHANNEL_ID = "biliaudio_playback"
        private const val NOTIFICATION_ID = 0x1010

        /**
         * 确保后台播放服务已启动（可重复调用，已启动时等价于一次 onStartCommand）。
         *
         * 由 [PlaybackEngine] 在 setMediaItems + play() 之后调用，此时播放器已进入播放/缓冲状态，
         * 服务创建 MediaSession 后 Media3 会立即发布前台通知，不会触发前台服务超时。
         */
        fun ensureStarted(context: Context) {
            val intent = Intent(context, PlaybackService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.w(TAG, "启动播放服务失败", it) }
        }
    }

    private val transportCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
        .remove(Player.COMMAND_SET_MEDIA_ITEM)
        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        .remove(Player.COMMAND_RELEASE)
        .build()

    private var mediaSession: MediaSession? = null
    private var engine: PlaybackEngine? = null
    private var desktopLyricsController: DesktopLyricsController? = null
    private var artworkBitmapLoader: DataSourceBitmapLoader? = null
    private var notificationState: Pair<MediaSession.ControllerInfo, NotificationSkipVisibility>? = null
    private val notificationListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                )
            ) {
                val session = mediaSession ?: return
                val controller = session.mediaNotificationControllerInfo ?: return
                updateNotificationCommands(session, controller)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val playbackEngine = obtainEngine()
        if (playbackEngine == null) {
            // 理论上不会发生：服务只由播放引擎拉起；兜底避免空指针崩溃
            Log.w(TAG, "播放引擎尚未初始化，播放服务退出")
            Diag.log(DIAG_TAG, "service onCreate FAILED: engine not initialized → stopSelf")
            stopSelf()
            return
        }
        engine = playbackEngine
        Diag.log(DIAG_TAG, "service onCreate engine=ok")

        // 通知渠道（中文名用 App 名）+ 固定通知 id
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(NOTIFICATION_CHANNEL_ID)
                .setChannelName(R.string.app_name)
                .setNotificationId(NOTIFICATION_ID)
                .build(),
        )
        // 播放器空闲时也展示通知：保证 startForegroundService 后能立刻前台化，避免超时崩溃
        setShowNotificationForIdlePlayer(MediaSessionService.SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)

        // 通知栏封面加载器：带 UA/Referer，artworkData（bytes）与 artworkUri 都支持
        val bitmapLoader = DataSourceBitmapLoader.Builder(this)
            .setDataSourceFactory(
                DefaultDataSource.Factory(
                    this,
                    OkHttpDataSource.Factory(playbackEngine.httpClient)
                        .setDefaultRequestProperties(MediaHttp.baseHeaders()),
                ),
            )
            .build()
        artworkBitmapLoader = bitmapLoader

        val sessionPlayer = object : ForwardingPlayer(playbackEngine.exoPlayer) {
            override fun play() = playbackEngine.play()
            override fun pause() = playbackEngine.pause()
            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady) play() else pause()
            }

            // 传统媒体会话的上一首/下一首也应直接切换曲目。
            override fun seekToPrevious() = seekToPreviousMediaItem()
            override fun seekToNext() = seekToNextMediaItem()
            override fun seekToPreviousMediaItem() {
                Diag.log(DIAG_TAG, "session skip previous index=$currentMediaItemIndex")
                super.seekToPreviousMediaItem()
            }

            override fun seekToNextMediaItem() {
                Diag.log(DIAG_TAG, "session skip next index=$currentMediaItemIndex")
                super.seekToNextMediaItem()
            }
        }
        mediaSession = MediaSession.Builder(this, sessionPlayer)
            // 点通知回到 App
            .setSessionActivity(buildSessionActivity())
            .setBitmapLoader(bitmapLoader)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailablePlayerCommands(transportCommands)
                        .build()

                override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
                    if (session.isMediaNotificationController(controller)) {
                        updateNotificationCommands(session, controller)
                    }
                }

                override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
                    if (notificationState?.first == controller) notificationState = null
                }
            })
            .build()
        playbackEngine.exoPlayer.addListener(notificationListener)
        // 本 App 的 UI 不创建 MediaController（只通过单例引擎控制 ExoPlayer），
        // 所以这里主动把 session 注册给服务：注册后 Media3 才会根据播放状态生成/更新
        // 媒体通知并调用 startForeground（否则 startForegroundService 会超时崩溃）。
        mediaSession?.let { addSession(it) }
        val appContainer = (application as BiliAudioApp).container
        runCatching {
            DesktopLyricsController(
                appContext = applicationContext,
                player = playbackEngine.exoPlayer,
                playbackController = playbackEngine,
                lyricsSession = appContainer.currentLyrics,
                settingsRepository = appContainer.settingsRepository,
                appForeground = (application as BiliAudioApp).appVisibility.isForeground,
            ).also { controller ->
                desktopLyricsController = controller
                controller.start()
            }
        }.onFailure {
            Diag.log(DIAG_TAG, "desktop lyrics start FAILED: ${it.javaClass.simpleName}: ${it.message}", it)
        }
        Diag.log(DIAG_TAG, "service session created (notification/lockscreen ready)")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用户从最近任务划掉 App：正在播放则继续后台播放，否则关闭服务
        val player = mediaSession?.player
        val keepAlive = player != null && player.playWhenReady && player.mediaItemCount > 0
        Diag.log(
            DIAG_TAG,
            "taskRemoved playWhenReady=${player?.playWhenReady} " +
                "items=${player?.mediaItemCount} → ${if (keepAlive) "keep" else "stopSelf"}",
        )
        if (!keepAlive) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        Diag.log(DIAG_TAG, "service onDestroy")
        desktopLyricsController?.stop()
        desktopLyricsController = null
        engine?.exoPlayer?.removeListener(notificationListener)
        engine?.pauseImmediately()
        mediaSession?.let { session ->
            removeSession(session)
            session.release()
        }
        mediaSession = null
        artworkBitmapLoader = null
        engine = null
        super.onDestroy()
    }

    private fun updateNotificationCommands(session: MediaSession, controller: MediaSession.ControllerInfo) {
        val player = session.player
        val skip = notificationSkipVisibility(
            player.currentMediaItemIndex,
            player.mediaItemCount,
            player.repeatMode,
            player.shuffleModeEnabled,
        )
        val state = controller to skip
        if (notificationState == state) return
        val (hidePrevious, hideNext) = skip
        val commands = transportCommands.buildUpon()
            .removeIf(Player.COMMAND_SEEK_TO_PREVIOUS, hidePrevious)
            .removeIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, hidePrevious)
            .removeIf(Player.COMMAND_SEEK_TO_NEXT, hideNext)
            .removeIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, hideNext)
            .build()
        notificationState = state
        session.setAvailableCommands(controller, MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS, commands)
        Diag.log(DIAG_TAG, "notification skip hidePrevious=$hidePrevious hideNext=$hideNext")
    }

    /** 从进程内单例或 AppContainer 取播放引擎（服务与 UI 共用同一个 ExoPlayer）。 */
    private fun obtainEngine(): PlaybackEngine? {
        PlaybackEngine.peek()?.let { return it }
        return runCatching {
            val app = application as BiliAudioApp
            app.container.playbackController as? PlaybackEngine
        }.getOrNull()
    }

    /** 媒体通知点击后回到应用主界面。 */
    private fun buildSessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}


internal data class NotificationSkipVisibility(val hidePrevious: Boolean, val hideNext: Boolean)

internal fun notificationSkipVisibility(
    index: Int,
    count: Int,
    repeatMode: Int,
    shuffle: Boolean,
): NotificationSkipVisibility {
    if (count == 0) return NotificationSkipVisibility(true, true)
    // 通用上一首命令在首曲仍可重播本曲。
    val sequential = repeatMode == Player.REPEAT_MODE_OFF && !shuffle
    return NotificationSkipVisibility(
        hidePrevious = sequential && index <= 0,
        hideNext = sequential && index >= count - 1,
    )
}
