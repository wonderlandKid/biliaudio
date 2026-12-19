package com.wonderlandkid.biliaudio.player

import android.app.AppOpsManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.wonderlandkid.biliaudio.BiliAudioApp
import com.wonderlandkid.biliaudio.MainActivity
import com.wonderlandkid.biliaudio.R
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsController
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsMediaAction
import com.wonderlandkid.biliaudio.player.desktop.desktopLyricsMediaAction
import com.wonderlandkid.biliaudio.player.desktop.desktopLyricsMediaLabel
import com.wonderlandkid.biliaudio.player.desktop.desktopLyricsMediaSupported
import com.wonderlandkid.biliaudio.player.desktop.isDesktopLyricsControllerAllowed
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
        private const val ACTION_DESKTOP_LYRICS = "com.wonderlandkid.biliaudio.DESKTOP_LYRICS"
        private val desktopLyricsCommand = SessionCommand(ACTION_DESKTOP_LYRICS, Bundle.EMPTY)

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

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var engine: PlaybackEngine? = null
    private var desktopLyricsController: DesktopLyricsController? = null
    private var artworkBitmapLoader: DataSourceBitmapLoader? = null
    private var notificationState: Pair<MediaSession.ControllerInfo, NotificationSkipVisibility>? = null
    private var settingsRepository: SettingsRepository? = null
    private var appOpsManager: AppOpsManager? = null
    private var lastMediaButtonAction: DesktopLyricsMediaAction? = null
    private val appOpsListener = AppOpsManager.OnOpChangedListener { _, _ ->
        serviceScope.launch { refreshDesktopLyricsButton() }
    }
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
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.app_name)
            .setNotificationId(NOTIFICATION_ID)
            .build()
            // Media3 默认小图标是圆形播放符号，部分 ROM 会把它画在媒体卡片封面右下角，
            // 看起来像封面自带角标；换成音符，明确是应用通知图标。
            .apply { setSmallIcon(R.drawable.ic_stat_biliaudio) }
        setMediaNotificationProvider(notificationProvider)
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

            // 系统媒体会话的 Seek/Stop 也走引擎的取消边界，避免待执行的 FLAC 恢复在新位置或停止后重启。
            override fun seekTo(positionMs: Long) {
                playbackEngine.cancelPendingFlacRecovery("media session seek")
                Diag.log(DIAG_TAG, "session seek index=$currentMediaItemIndex target=${positionMs}ms")
                playbackEngine.seekToTrackPosition(positionMs)
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                if (mediaItemIndex == currentMediaItemIndex) {
                    seekTo(positionMs)
                } else {
                    playbackEngine.cancelPendingFlacRecovery("media session seek item")
                    Diag.log(DIAG_TAG, "session seek item=$mediaItemIndex target=${positionMs}ms")
                    super.seekTo(mediaItemIndex, positionMs)
                }
            }

            override fun stop() {
                playbackEngine.cancelPendingFlacRecovery("media session stop")
                Diag.log(DIAG_TAG, "session stop index=$currentMediaItemIndex")
                super.stop()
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
                ): MediaSession.ConnectionResult {
                    val builder = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailablePlayerCommands(transportCommands)
                    // 只在系统媒体通知/系统 UI 控制器上开放自定义动作，避免向普通客户端扩散。
                    if (isSystemMediaController(session, controller) && desktopLyricsMediaSupported(Build.VERSION.SDK_INT)) {
                        builder.setAvailableSessionCommands(
                            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                                .add(desktopLyricsCommand)
                                .build(),
                        )
                    }
                    return builder.build()
                }

                override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
                    if (session.isMediaNotificationController(controller)) {
                        updateNotificationCommands(session, controller)
                        refreshDesktopLyricsButton()
                    }
                }

                override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
                    if (notificationState?.first == controller) notificationState = null
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    command: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (command.customAction != ACTION_DESKTOP_LYRICS) {
                        return super.onCustomCommand(session, controller, command, args)
                    }
                    if (!desktopLyricsMediaSupported(Build.VERSION.SDK_INT)) {
                        return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                    }
                    if (!isSystemMediaController(session, controller)) {
                        Diag.log(DIAG_TAG, "desktop lyrics button rejected package=${controller.packageName}")
                        return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
                    }
                    performDesktopLyricsAction()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .build()
        playbackEngine.exoPlayer.addListener(notificationListener)
        // 本 App 的 UI 不创建 MediaController（只通过单例引擎控制 ExoPlayer），
        // 所以这里主动把 session 注册给服务：注册后 Media3 才会根据播放状态生成/更新
        // 媒体通知并调用 startForeground（否则 startForegroundService 会超时崩溃）。
        val appContainer = (application as BiliAudioApp).container
        settingsRepository = appContainer.settingsRepository
        // 必须在 addSession 触发媒体通知控制器连接前设置好按钮偏好，
        // 否则 onConnect 时平台自定义布局为空，后续不会再重新生成 custom action。
        startDesktopLyricsMediaButton()
        mediaSession?.let { addSession(it) }
        runCatching {
            DesktopLyricsController(
                appContext = applicationContext,
                player = playbackEngine.exoPlayer,
                playbackController = playbackEngine,
                lyricsSession = appContainer.currentLyrics,
                settingsRepository = appContainer.settingsRepository,
                appearancePreferences = appContainer.desktopLyricsAppearance,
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
        serviceScope.cancel()
        runCatching { appOpsManager?.stopWatchingMode(appOpsListener) }
        appOpsManager = null
        settingsRepository = null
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

    /**
     * 媒体卡片按钮随开关/锁定/授权变化刷新。自定义命令只在系统媒体控制器连接时可用，
     * 普通第三方客户端不会收到这个按钮。
     */
    private fun startDesktopLyricsMediaButton() {
        if (!desktopLyricsMediaSupported(Build.VERSION.SDK_INT)) return
        val repo = settingsRepository ?: return
        appOpsManager = getSystemService(AppOpsManager::class.java)
        runCatching {
            appOpsManager?.startWatchingMode(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                packageName,
                appOpsListener,
            )
        }.onFailure { Diag.log(DIAG_TAG, "watch overlay appop for media button failed", it) }
        serviceScope.launch {
            repo.settings
                .map { it.desktopLyricsEnabled to it.desktopLyricsLocked }
                .distinctUntilChanged()
                .collect { refreshDesktopLyricsButton() }
        }
        refreshDesktopLyricsButton()
    }

    private fun refreshDesktopLyricsButton() {
        if (!desktopLyricsMediaSupported(Build.VERSION.SDK_INT)) return
        val session = mediaSession ?: return
        val repo = settingsRepository ?: return
        val settings = repo.settings.value
        val permission = Settings.canDrawOverlays(this)
        val action = desktopLyricsMediaAction(
            enabled = settings.desktopLyricsEnabled,
            locked = settings.desktopLyricsLocked,
            permissionGranted = permission,
        )
        if (lastMediaButtonAction == action) return
        lastMediaButtonAction = action
        session.setMediaButtonPreferences(listOf(buildDesktopLyricsButton(action)))
        Diag.log(
            DIAG_TAG,
            "media button action=$action enabled=${settings.desktopLyricsEnabled} " +
                "locked=${settings.desktopLyricsLocked} permission=$permission",
        )
    }

    private fun buildDesktopLyricsButton(action: DesktopLyricsMediaAction): CommandButton {
        val builder = when (action) {
            DesktopLyricsMediaAction.ENABLE -> CommandButton.Builder(CommandButton.ICON_SUBTITLES_OFF)
            DesktopLyricsMediaAction.LOCK -> CommandButton.Builder(CommandButton.ICON_SUBTITLES)
            // 自定义 drawable 不能直接传给 Builder(int)：该参数是 media3 的 Icon 常量。
            DesktopLyricsMediaAction.DISABLE -> CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setCustomIconResId(R.drawable.ic_desktop_lyrics_lock)

            DesktopLyricsMediaAction.OPEN_SETTINGS -> CommandButton.Builder(CommandButton.ICON_SETTINGS)
        }
        return builder
            .setSessionCommand(desktopLyricsCommand)
            .setDisplayName(desktopLyricsMediaLabel(action))
            // 只占用 overflow：API 33+ 的媒体卡片会把 forward 槽位映射成下一首，
            // 替换现有播放键；overflow 能保留完整的上一首/播放/下一首。
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    }

    /** 系统媒体通知控制器（SystemUI）及 Android 系统包；其他 App 的 ControllerInfo 不放行。 */
    private fun isSystemMediaController(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): Boolean = isDesktopLyricsControllerAllowed(
        packageName = controller.packageName,
        isMediaNotificationController = session.isMediaNotificationController(controller),
    )

    private fun performDesktopLyricsAction() {
        val repo = settingsRepository ?: return
        val settings = repo.settings.value
        val action = desktopLyricsMediaAction(
            enabled = settings.desktopLyricsEnabled,
            locked = settings.desktopLyricsLocked,
            permissionGranted = Settings.canDrawOverlays(this),
        )
        Diag.log(DIAG_TAG, "media button click action=$action")
        if (action == DesktopLyricsMediaAction.OPEN_SETTINGS) {
            Toast.makeText(this, "请到应用设置开启桌面歌词悬浮窗权限", Toast.LENGTH_SHORT).show()
            return
        }
        serviceScope.launch {
            when (action) {
                DesktopLyricsMediaAction.ENABLE -> repo.setDesktopLyricsEnabled(true)
                DesktopLyricsMediaAction.LOCK -> repo.setDesktopLyricsLocked(true)
                DesktopLyricsMediaAction.DISABLE -> repo.setDesktopLyricsEnabled(false)
                DesktopLyricsMediaAction.OPEN_SETTINGS -> Unit
            }
            refreshDesktopLyricsButton()
        }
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
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .apply {
                // 此处会覆盖 onConnect 设置的可用命令；通知控制器必须保留桌面歌词自定义命令，
                // 否则平台 PlaybackState 不会把该按钮转成 custom action。
                if (isSystemMediaController(session, controller) &&
                    desktopLyricsMediaSupported(Build.VERSION.SDK_INT)
                ) {
                    add(desktopLyricsCommand)
                }
            }
            .build()
        session.setAvailableCommands(controller, sessionCommands, commands)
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
