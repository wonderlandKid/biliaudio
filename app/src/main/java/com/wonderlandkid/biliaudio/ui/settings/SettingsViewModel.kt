package com.wonderlandkid.biliaudio.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.model.ArchiveZip
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.repository.AuthRepository
import com.wonderlandkid.biliaudio.data.repository.AuthState
import com.wonderlandkid.biliaudio.data.repository.LibraryArchiveRepository
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.data.repository.UserDataBackupRepository
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsAppearancePreferences
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.wonderlandkid.biliaudio.util.readBounded
import java.io.IOException

/**
 * 设置页 ViewModel：账号态、播放音质、深色模式、备份与恢复。
 *
 * 所有写入都通过 [SettingsRepository] / [LibraryArchiveRepository]，
 * 状态由仓库的 StateFlow 回流，页面只负责展示与触发。
 */
internal class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val desktopLyricsAppearancePreferences: DesktopLyricsAppearancePreferences,
    private val authRepository: AuthRepository,
    private val libraryArchiveRepository: LibraryArchiveRepository,
    private val userDataBackupRepository: UserDataBackupRepository,
    private val appContext: Context,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val desktopLyricsAppearance = desktopLyricsAppearancePreferences.appearance
    val authState: StateFlow<AuthState> = authRepository.authState

    /** 最近一次「覆盖全库」前的自动备份时间（毫秒），null 表示暂无。 */
    private val _lastAutoBackupAt = MutableStateFlow<Long?>(null)
    val lastAutoBackupAt: StateFlow<Long?> = _lastAutoBackupAt.asStateFlow()

    /** 是否正在导出音乐库 ZIP。 */
    private val _isExportingZip = MutableStateFlow(false)
    val isExportingZip: StateFlow<Boolean> = _isExportingZip.asStateFlow()

    /** 一次性提示（退出登录 / 导出结果等）。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        // 进入设置页时刷新一次登录态（可能在其他设备退出 / Cookie 失效）；失败时保持当前展示
        viewModelScope.launch {
            try {
                authRepository.refresh()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // 刷新失败不阻塞设置页
            }
        }
        refreshLastAutoBackup()
    }

    /** 刷新「上次自动备份」时间（读取私有备份目录，切 IO）。 */
    fun refreshLastAutoBackup() {
        viewModelScope.launch {
            val timestamp = withContext(Dispatchers.IO) {
                runCatching { libraryArchiveRepository.lastAutoBackupAt() }.getOrNull()
            }
            _lastAutoBackupAt.value = timestamp
        }
    }

    fun exportZip(uri: Uri) = launchBackup("export ZIP", "导出音乐库", _isExportingZip) {
        withContext(Dispatchers.IO) {
            val entries = libraryArchiveRepository.exportTreeEntries()
            val output = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("无法写入所选文件")
            output.use { ArchiveZip.write(it, entries) }
        }
        "已导出音乐库 ZIP，可直接发送给朋友"
    }

    fun exportUserData(uri: Uri) = launchBackup("export user data", "导出用户数据") {
        withContext(Dispatchers.IO) {
            val jsonText = userDataBackupRepository.exportJson()
            val output = appContext.contentResolver.openOutputStream(uri)
                ?: throw IOException("无法写入所选文件")
            output.use { it.write(jsonText.toByteArray(Charsets.UTF_8)) }
        }
        "已导出歌单与听歌统计"
    }

    fun importUserData(uri: Uri) = launchBackup("import user data", "导入用户数据") {
        val report = withContext(Dispatchers.IO) {
            val text = readDocumentBytes(uri, MAX_USER_DATA_BYTES).toString(Charsets.UTF_8)
            userDataBackupRepository.importJson(text)
        }
        val warning = report.warnings.firstOrNull()?.let { "；$it" }.orEmpty()
        "用户数据导入完成：新建歌单 ${report.playlistsCreated} / 合并 ${report.playlistsMerged} / " +
            "恢复歌曲 ${report.entriesRestored} / 统计 ${report.statsRestored}$warning"
    }

    private fun launchBackup(
        logName: String,
        action: String,
        busy: MutableStateFlow<Boolean>? = null,
        operation: suspend () -> String,
    ) {
        if (busy != null && !busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _messages.tryEmit(operation())
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Diag.log("Settings", "$logName FAILED", t)
                _messages.tryEmit("${action}失败：${messageOf(t)}")
            } finally {
                busy?.value = false
            }
        }
    }

    /** 读取单个 SAF 文档的字节（带大小上限）。 */
    private fun readDocumentBytes(uri: Uri, maxBytes: Int): ByteArray {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取文件")
        input.use { stream ->
            return stream.readBounded(maxBytes, "单个文件超过 ${maxBytes / 1024 / 1024} MB 限制")
        }
    }

    private fun messageOf(t: Throwable): String =
        t.message?.takeIf { it.isNotBlank() } ?: "未知错误"

    /** 维测日志开关（立即生效并持久化）。 */
    fun setDiagnosticLogsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                // 关闭前先记一条，便于回溯是谁关的；本身也遵守开关
                if (!enabled) Diag.log("App", "diagnostic logs disabled by user")
                settingsRepository.setDiagnosticLogsEnabled(enabled)
                Diag.enabled = enabled
                if (enabled) Diag.log("App", "diagnostic logs enabled by user")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Diag.log("Settings", "save diagnosticLogs FAILED", t)
                _messages.tryEmit("保存诊断日志设置失败：${t.message ?: "未知错误"}")
            }
        }
    }

    /** 桌面歌词开关（设备本地；悬浮窗授权由设置页负责引导）。 */
    fun setDesktopLyricsEnabled(enabled: Boolean) = launchSettingsUpdate(
        successLog = "desktop lyrics enabled=$enabled",
        failureLog = "save desktopLyrics FAILED",
        failureMessage = "保存桌面歌词设置失败",
    ) { settingsRepository.setDesktopLyricsEnabled(enabled) }

    fun setDesktopLyricsLocked(locked: Boolean) = launchSettingsUpdate(
        successLog = "desktop lyrics locked=$locked",
        failureLog = "save desktopLyricsLocked FAILED",
        failureMessage = "保存桌面歌词锁定失败",
    ) { settingsRepository.setDesktopLyricsLocked(locked) }

    fun setDesktopLyricsBackgroundEnabled(enabled: Boolean) {
        desktopLyricsAppearancePreferences.setBackgroundEnabled(enabled)
        Diag.log("Settings", "desktop lyrics background enabled=$enabled")
    }

    fun setDesktopLyricsFixedBackgroundWidth(fixed: Boolean) {
        desktopLyricsAppearancePreferences.setFixedBackgroundWidth(fixed)
        Diag.log("Settings", "desktop lyrics fixed background width=$fixed")
    }

    fun setDesktopLyricsBackgroundCoversTranslation(covers: Boolean) {
        desktopLyricsAppearancePreferences.setBackgroundCoversTranslation(covers)
        Diag.log("Settings", "desktop lyrics background covers translation=$covers")
    }

    fun resetDesktopLyricsPosition() = launchSettingsUpdate(
        successLog = "desktop lyrics position reset",
        failureLog = "reset desktopLyricsPosition FAILED",
        failureMessage = "恢复桌面歌词位置失败",
    ) { settingsRepository.setDesktopLyricsPosition(null, null) }

    fun setAudioQuality(preference: AudioQualityPreference) = launchSettingsUpdate(
        successLog = null,
        failureLog = "save audioQuality FAILED",
        failureMessage = "保存音质设置失败",
    ) { settingsRepository.setAudioQuality(preference) }

    /** @param dark null = 跟随系统，false = 浅色，true = 深色 */
    fun setDarkTheme(dark: Boolean?) = launchSettingsUpdate(
        successLog = null,
        failureLog = "save darkTheme FAILED",
        failureMessage = "保存外观设置失败",
    ) { settingsRepository.setDarkTheme(dark) }

    fun logout() {
        viewModelScope.launch {
            try {
                authRepository.logout()
                _messages.tryEmit("已退出登录")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Diag.log("Auth", "logout FAILED", t)
                _messages.tryEmit("退出登录失败：${t.message ?: "未知错误"}")
            }
        }
    }

    /** 统一设置写入：保留逐项成功日志与失败提示，取消继续上抛。 */
    private fun launchSettingsUpdate(
        successLog: String?,
        failureLog: String,
        failureMessage: String,
        update: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            try {
                update()
                if (successLog != null) Diag.log("Settings", successLog)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Diag.log("Settings", failureLog, t)
                _messages.tryEmit("$failureMessage：${t.message ?: "未知错误"}")
            }
        }
    }

    private companion object {
        private const val MAX_USER_DATA_BYTES = 8 * 1024 * 1024

    }
}
