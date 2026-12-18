package com.wonderlandkid.biliaudio.ui.settings

import com.wonderlandkid.biliaudio.player.spectrum.SeekStyle
import com.wonderlandkid.biliaudio.ui.navigation.LocalMiniPlayerContentInset
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.repository.AuthState
import com.wonderlandkid.biliaudio.player.PlaybackSourcePreference
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsAppearance
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupHeader
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.components.BiliNavigationRow
import com.wonderlandkid.biliaudio.ui.components.BiliPageHeader
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.template.BiliSnackbarHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.entrance
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 设置页（底部导航 Tab）：
 * 展示顺序：页头/账号 → 播放（音质、在线播放优先、响度管理、播放进度条）→
 * 桌面歌词（API 26+ 独立分区，开启后显示位置选项）→ 外观（深色模式）→
 * 存储（缓存管理、歌词管理）→ 备份与恢复（音乐库备份、歌单与听歌统计备份）→ 诊断与维护。
 *
 * @param onOpenLogin 未登录时点击「去登录」的回调（由导航层打开扫码登录页）
 * @param onOpenBackupImport 点击「导入 / 恢复」的回调（由导航层打开独立的归档导入页）
 * @param onOpenDiagnostics 点击「诊断日志」的回调（由导航层打开诊断日志页）
 * @param onOpenCacheManagement 点击「缓存管理」的回调（由导航层打开缓存管理页）
 */
@Composable
fun SettingsScreen(
    onOpenLogin: () -> Unit,
    onOpenBackupImport: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenCacheManagement: () -> Unit = {},
    onOpenLyricsManagement: () -> Unit,
    onOpenLoudness: () -> Unit,
    modifier: Modifier = Modifier,
    /** 由 AppNavHost 持有的滚动位置：跨「设置 → 诊断/缓存」返回时保持原位。 */
    listState: LazyListState = rememberLazyListState(),
) {
    val viewModel: SettingsViewModel = appViewModel { container ->
        SettingsViewModel(
            settingsRepository = container.settingsRepository,
            desktopLyricsAppearancePreferences = container.desktopLyricsAppearance,
            authRepository = container.authRepository,
            libraryArchiveRepository = container.libraryArchiveRepository,
            userDataBackupRepository = container.userDataBackupRepository,
            appContext = container.appContext,
        )
    }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val desktopLyricsAppearance by viewModel.desktopLyricsAppearance.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val lastAutoBackupAt by viewModel.lastAutoBackupAt.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 悬浮窗授权：待处理标记放在页面级并 saveable，Activity 重建后仍能消费一次。
    val context = LocalContext.current
    var overlayPermissionGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var pendingOverlayPermission by rememberSaveable { mutableStateOf(false) }

    fun requestOverlayPermission() {
        if (pendingOverlayPermission) return
        pendingOverlayPermission = true
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } catch (_: ActivityNotFoundException) {
            pendingOverlayPermission = false
            scope.launch { snackbarHostState.showSnackbar("无法打开悬浮窗授权页，请到系统设置手动授权") }
        }
    }

    LifecycleResumeEffect(settings.desktopLyricsEnabled) {
        val granted = Settings.canDrawOverlays(context)
        overlayPermissionGranted = granted
        if (pendingOverlayPermission) {
            pendingOverlayPermission = false
            if (granted) {
                viewModel.setDesktopLyricsEnabled(true)
            } else {
                if (settings.desktopLyricsEnabled) viewModel.setDesktopLyricsEnabled(false)
                scope.launch { snackbarHostState.showSnackbar("未授予悬浮窗权限，桌面歌词未开启") }
            }
        } else if (settings.desktopLyricsEnabled && !granted) {
            viewModel.setDesktopLyricsEnabled(false)
            scope.launch { snackbarHostState.showSnackbar("悬浮窗权限已失效，桌面歌词已关闭") }
        }
        onPauseOrDispose { }
    }
    val isExportingTree by viewModel.isExportingTree.collectAsStateWithLifecycle()
    val isImportingTree by viewModel.isImportingTree.collectAsStateWithLifecycle()
    val treeImportReport by viewModel.treeImportResult.collectAsStateWithLifecycle()

    // 用户数据（歌单/统计）独立 JSON 备份：与音乐库归档完全分开
    val userDataExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) viewModel.exportUserData(uri) }
    val userDataImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importUserData(uri) }

    // 目录归档：导出到文件夹 / 从文件夹导入（SAF 选择目录）
    val treeExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.exportTreeToFolder(uri)
    }
    var pendingTreeImportUri by remember { mutableStateOf<Uri?>(null) }
    var treeImportMode by remember { mutableStateOf(ArchiveImportMode.MERGE) }
    val treeImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            treeImportMode = ArchiveImportMode.MERGE
            pendingTreeImportUri = uri
        }
    }
    var showLogoutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message -> snackbarHostState.showSnackbar(message) }
    }
    // 从导入页返回时可能刚产生自动备份，重新读取一次
    LaunchedEffect(Unit) {
        viewModel.refreshLastAutoBackup()
    }
    // 诊断日志行数（设置页入口展示用，定期刷新）
    var diagLineCount by remember { mutableStateOf(Diag.lineCount()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            diagLineCount = Diag.lineCount()
            delay(2000)
        }
    }

    val hasDesktopLyrics = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    // 仅首屏顶部播放区播放 0..3 错峰入场；滚出后重新进入不再重播，避免恢复滚动位置等待。
    val firstScreenEntrance = remember { mutableSetOf<Int>() }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                // 与发现/音乐库一致：页头由 BiliPageHeader 自带水平 Spacing.lg
                top = Spacing.md,
                bottom = Spacing.xxxl + LocalMiniPlayerContentInset.current,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            item(key = "header", contentType = "header") {
                BiliPageHeader(title = "设置")
            }
            item(key = "account", contentType = "account") {
                SettingsPadded {
                    AccountCard(
                        authState = authState,
                        onOpenLogin = onOpenLogin,
                        onLogoutClick = { showLogoutDialog = true },
                    )
                }
            }
            item(key = "playback_title", contentType = "section_title") {
                SettingsPadded(
                    entranceOrder = rememberFirstScreenEntranceOrder(0, firstScreenEntrance),
                ) { SectionTitle("播放") }
            }
            item(key = "audio_quality", contentType = "audio_quality") {
                SettingsPadded(
                    entranceOrder = rememberFirstScreenEntranceOrder(1, firstScreenEntrance),
                ) {
                    AudioQualityCard(
                        selected = settings.audioQuality,
                        onSelect = viewModel::setAudioQuality,
                    )
                }
            }
            item(key = "playback_source", contentType = "playback_source") {
                SettingsPadded(
                    entranceOrder = rememberFirstScreenEntranceOrder(2, firstScreenEntrance),
                ) {
                    BiliGroup(contentPadding = PaddingValues(0.dp)) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        var preferOnline by remember(context) { mutableStateOf(PlaybackSourcePreference.isOnlineFirst(context)) }
                        val toggle = {
                            val next = !preferOnline
                            PlaybackSourcePreference.setOnlineFirst(context, next)
                            preferOnline = next
                        }
                        BiliGroupItem(
                            title = "在线播放优先",
                            subtitle = if (preferOnline) "优先联网，失败时尝试本地缓存"
                                else "有本地缓存时优先使用",
                            onClick = toggle,
                            leading = {
                                Icon(
                                    imageVector = Icons.Rounded.Storage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                                )
                            },
                            trailing = {
                                Switch(
                                    checked = preferOnline,
                                    onCheckedChange = { toggle() },
                                )
                            },
                        )
                    }
                }
            }
            item(key = "loudness", contentType = "loudness") {
                SettingsPadded(
                    entranceOrder = rememberFirstScreenEntranceOrder(3, firstScreenEntrance),
                ) {
                    SettingsNavigationCard(
                        icon = Icons.Rounded.GraphicEq,
                        title = "响度管理",
                        subtitle = "播放策略、响度资料库与分析任务",
                        onClick = onOpenLoudness,
                    )
                }
            }
            item(key = "seek_visualization", contentType = "seek_visualization") {
                SettingsPadded { SeekVisualizationCard() }
            }
            if (hasDesktopLyrics) {
                item(key = "desktop_lyrics_title", contentType = "section_title") {
                    SettingsPadded { SectionTitle("桌面歌词") }
                }
                item(key = "desktop_lyrics", contentType = "desktop_lyrics") {
                    SettingsPadded {
                        DesktopLyricsCard(
                            enabled = settings.desktopLyricsEnabled,
                            permissionGranted = overlayPermissionGranted,
                            awaitingPermission = pendingOverlayPermission,
                            onToggle = {
                                when {
                                    settings.desktopLyricsEnabled -> viewModel.setDesktopLyricsEnabled(false)
                                    overlayPermissionGranted -> viewModel.setDesktopLyricsEnabled(true)
                                    else -> requestOverlayPermission()
                                }
                            },
                            onRequestPermission = ::requestOverlayPermission,
                            appearance = desktopLyricsAppearance,
                            onBackgroundChange = viewModel::setDesktopLyricsBackgroundEnabled,
                            onFixedBackgroundWidthChange = viewModel::setDesktopLyricsFixedBackgroundWidth,
                            onBackgroundCoversTranslationChange = viewModel::setDesktopLyricsBackgroundCoversTranslation,
                        )
                    }
                }
                if (settings.desktopLyricsEnabled) {
                    item(key = "desktop_lyrics_options", contentType = "desktop_lyrics_options") {
                        SettingsPadded {
                            DesktopLyricsOptionsCard(
                                locked = settings.desktopLyricsLocked,
                                onLockChange = viewModel::setDesktopLyricsLocked,
                                onResetPosition = viewModel::resetDesktopLyricsPosition,
                            )
                        }
                    }
                }
            }
            item(key = "appearance_title", contentType = "section_title") {
                SettingsPadded { SectionTitle("外观") }
            }
            item(key = "dark_theme", contentType = "dark_theme") {
                SettingsPadded {
                    DarkThemeCard(
                        darkTheme = settings.darkTheme,
                        onSelect = viewModel::setDarkTheme,
                    )
                }
            }
            item(key = "storage_title", contentType = "section_title") {
                SettingsPadded { SectionTitle("存储") }
            }
            item(key = "cache_management", contentType = "cache_management") {
                SettingsPadded {
                    SettingsNavigationCard(
                        icon = Icons.Rounded.Storage,
                        title = "缓存管理",
                        subtitle = "查看和清理已缓存的专辑音频",
                        onClick = onOpenCacheManagement,
                    )
                }
            }
            item(key = "lyrics_management", contentType = "lyrics_management") {
                SettingsPadded {
                    SettingsNavigationCard(
                        icon = Icons.Rounded.LibraryMusic,
                        title = "歌词管理",
                        subtitle = "按艺术家和专辑管理本地歌词",
                        onClick = onOpenLyricsManagement,
                    )
                }
            }
            item(key = "backup_title", contentType = "section_title") {
                SettingsPadded { SectionTitle("备份与恢复") }
            }
            item(key = "backup_restore", contentType = "backup_restore") {
                SettingsPadded {
                    BackupRestoreCard(
                        isExportingTree = isExportingTree,
                        isImportingTree = isImportingTree,
                        lastAutoBackupAt = lastAutoBackupAt,
                        onImportShareClick = onOpenBackupImport,
                        onExportTreeClick = { treeExportLauncher.launch(null) },
                        onImportTreeClick = { treeImportLauncher.launch(null) },
                    )
                }
            }
            item(key = "user_data_backup", contentType = "user_data_backup") {
                SettingsPadded {
                    UserDataBackupCard(
                        onExport = {
                            userDataExportLauncher.launch(buildUserDataFileName())
                        },
                        onImport = {
                            userDataImportLauncher.launch(
                                arrayOf("application/json", "text/plain", "application/octet-stream"),
                            )
                        },
                    )
                }
            }
            item(key = "diagnostics_title", contentType = "section_title") {
                SettingsPadded { SectionTitle("诊断与维护") }
            }
            item(key = "diagnostics_toggle", contentType = "diagnostics_toggle") {
                SettingsPadded {
                    DiagnosticsToggleCard(
                        enabled = settings.diagnosticLogsEnabled,
                        onCheckedChange = viewModel::setDiagnosticLogsEnabled,
                    )
                }
            }
            item(key = "diagnostics_log", contentType = "diagnostics_log") {
                SettingsPadded {
                    SettingsNavigationCard(
                        icon = Icons.Rounded.BugReport,
                        title = "诊断日志",
                        subtitle = "查看、复制或导出运行日志",
                        detail = "$diagLineCount 行",
                        onClick = onOpenDiagnostics,
                    )
                }
            }
        }
        BiliSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
            bottomInset = Spacing.lg + LocalMiniPlayerContentInset.current,
        )
    }

    // 从文件夹恢复：先选恢复方式（合并 / 仅更新分割点 / 覆盖全库）
    val treeImportUri = pendingTreeImportUri
    if (treeImportUri != null) {
        AlertDialog(
            onDismissRequest = { pendingTreeImportUri = null },
            title = { Text("从备份恢复") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = "读取本应用导出的备份文件夹，请选择恢复方式：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TreeImportModeOption(
                        label = "合并导入",
                        description = "按 BV + 分 P 匹配：不存在新建，已存在更新元信息与分曲",
                        selected = treeImportMode == ArchiveImportMode.MERGE,
                        onSelect = { treeImportMode = ArchiveImportMode.MERGE },
                    )
                    TreeImportModeOption(
                        label = "仅更新分割点",
                        description = "只更新已存在专辑的分曲，不新建专辑、不改元信息",
                        selected = treeImportMode == ArchiveImportMode.SEGMENTS_ONLY,
                        onSelect = { treeImportMode = ArchiveImportMode.SEGMENTS_ONLY },
                    )
                    TreeImportModeOption(
                        label = "覆盖全库",
                        description = "先校验备份并自动备份当前音乐库，再替换在线专辑",
                        selected = treeImportMode == ArchiveImportMode.REPLACE,
                        onSelect = { treeImportMode = ArchiveImportMode.REPLACE },
                        isDanger = true,
                    )
                    if (treeImportMode == ArchiveImportMode.REPLACE) {
                        Text(
                            text = "覆盖会移除备份中没有的在线专辑，以及它们关联的歌单条目和听歌统计；" +
                                "手机文件夹导入的专辑会保留。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = "音质、深色模式和「记录诊断日志」会恢复为备份中的设置。" +
                                "需要保留歌单与统计时，请先用「歌单与听歌统计备份」导出。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                val replacing = treeImportMode == ArchiveImportMode.REPLACE
                TextButton(
                    colors = if (replacing) {
                        ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    } else ButtonDefaults.textButtonColors(),
                    onClick = {
                        pendingTreeImportUri = null
                        viewModel.importTreeFromFolder(treeImportUri, treeImportMode)
                    },
                ) { Text(if (replacing) "覆盖全库" else "开始恢复") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTreeImportUri = null }) { Text("取消") }
            },
        )
    }

    // 目录导入结果：统计 + 覆盖全库时的自动备份路径
    val treeReport = treeImportReport
    if (treeReport != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissTreeImportResult,
            title = {
                val canceled = treeReport.mode == ArchiveImportMode.REPLACE && treeReport.backupFilePath == null
                Text(if (canceled) "覆盖已取消" else "恢复结果")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = "新建 ${treeReport.createdCount} · 更新 ${treeReport.updatedCount} · " +
                            "分曲更新 ${treeReport.segmentsUpdatedCount} · 跳过 ${treeReport.skippedCount} · " +
                            "失败 ${treeReport.failedCount}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (treeReport.mode == ArchiveImportMode.REPLACE) {
                        val backupPath = treeReport.backupFilePath
                        if (backupPath != null) {
                            Text(
                                text = "覆盖前已自动备份：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = backupPath,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = "本次覆盖未修改音乐库。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (treeReport.parseErrors.isNotEmpty()) {
                        Text(
                            text = "有 ${treeReport.parseErrors.size} 条导入提示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    treeReport.parseErrors.take(3).forEach { error ->
                        Text(error.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissTreeImportResult) { Text("确定") }
            },
        )
    }

    // 退出登录二次确认
    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("退出登录") },
            text = { Text("退出后部分高音质音频可能无法获取，确定要退出当前 B 站账号吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        viewModel.logout()
                    },
                ) {
                    Text("退出登录", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 组件
// ---------------------------------------------------------------------------

/**
 * 桌面歌词开关：开启前确认悬浮窗授权；从系统设置返回或恢复时重新读取实际授权。
 * 只在 API 26+ 展示（窗口类型从 O 开始才可用）。
 */
@Composable
private fun DesktopLyricsCard(
    enabled: Boolean,
    permissionGranted: Boolean,
    awaitingPermission: Boolean,
    onToggle: () -> Unit,
    onRequestPermission: () -> Unit,
    appearance: DesktopLyricsAppearance,
    onBackgroundChange: (Boolean) -> Unit,
    onFixedBackgroundWidthChange: (Boolean) -> Unit,
    onBackgroundCoversTranslationChange: (Boolean) -> Unit,
) {
    val rowClick: () -> Unit = {
        when {
            awaitingPermission -> Unit
            enabled && !permissionGranted -> onRequestPermission()
            else -> onToggle()
        }
    }
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = "桌面歌词",
            subtitle = when {
                awaitingPermission -> "正在等待系统悬浮窗授权…"
                enabled && !permissionGranted -> "悬浮窗权限不可用，点此重新授权"
                enabled -> "播放时在桌面显示当前歌词，回到应用自动隐藏"
                else -> "默认关闭；开启需授予「显示在其他应用上层」权限"
            },
            onClick = rowClick,
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        when {
                            awaitingPermission -> Unit
                            !checked -> onToggle()
                            permissionGranted -> onToggle()
                            else -> onRequestPermission()
                        }
                    },
                )
            },
        )
        BiliGroupItem(
            title = "黑色背景遮罩",
            subtitle = "提高桌面歌词在浅色背景上的对比度",
            onClick = { onBackgroundChange(!appearance.backgroundEnabled) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(checked = appearance.backgroundEnabled, onCheckedChange = onBackgroundChange)
            },
        )
        BiliGroupItem(
            title = "固定遮罩宽度",
            subtitle = if (appearance.fixedBackgroundWidth) {
                "保持调色盘滑杆设定的宽度"
            } else {
                "随歌词长度收缩，可在调色盘调整宽度上限"
            },
            enabled = appearance.backgroundEnabled,
            onClick = { onFixedBackgroundWidthChange(!appearance.fixedBackgroundWidth) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = appearance.fixedBackgroundWidth,
                    onCheckedChange = onFixedBackgroundWidthChange,
                    enabled = appearance.backgroundEnabled,
                )
            },
        )
        BiliGroupItem(
            title = "遮罩覆盖译文",
            subtitle = if (appearance.backgroundCoversTranslation) "同时覆盖主歌词与译文" else "只覆盖主歌词",
            enabled = appearance.backgroundEnabled,
            onClick = { onBackgroundCoversTranslationChange(!appearance.backgroundCoversTranslation) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = appearance.backgroundCoversTranslation,
                    onCheckedChange = onBackgroundCoversTranslationChange,
                    enabled = appearance.backgroundEnabled,
                )
            },
        )
    }
}

/** 桌面歌词锁定/恢复位置（只在总开关开启时出现）。 */
@Composable
private fun DesktopLyricsOptionsCard(
    locked: Boolean,
    onLockChange: (Boolean) -> Unit,
    onResetPosition: () -> Unit,
) {
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = "锁定位置",
            subtitle = if (locked) {
                "已锁定：触摸穿透到下方应用，在设置里解锁"
            } else {
                "拖动歌词调整位置；锁定后点击可穿透到下方应用"
            },
            onClick = { onLockChange(!locked) },
            leading = {
                Icon(
                    imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = locked,
                    onCheckedChange = onLockChange,
                )
            },
        )
        BiliGroupItem(
            title = "恢复默认位置",
            subtitle = "回到屏幕底部中央",
            onClick = onResetPosition,
            leading = {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    BiliGroupSectionTitle(title = title)
}

/** 设置卡片统一走通用分组模板。 */
@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BiliGroup(modifier = modifier, content = content)
}

/** 账号卡片：未登录 → 去登录；已登录 → 头像/昵称/退出。 */
@Composable
private fun AccountCard(
    authState: AuthState,
    onOpenLogin: () -> Unit,
    onLogoutClick: () -> Unit,
) {
    if (authState is AuthState.LoggedOut) {
        SettingsNavigationCard(
            icon = Icons.Rounded.Person,
            title = "去登录",
            subtitle = "显示账号资料并使用可用音质",
            onClick = onOpenLogin,
        )
        return
    }
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            when (authState) {
                is AuthState.LoggedIn -> {
                    CoverImage(
                        url = authState.profile.avatarUrl,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape),
                        cornerRadius = 28.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = authState.profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "UID ${authState.profile.mid}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onLogoutClick,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                        ),
                        contentPadding = PaddingValues(horizontal = Spacing.md),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("退出登录")
                    }
                }

                AuthState.Unknown -> {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "正在检查登录状态…",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "登录后可展示头像昵称与可用音质",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                }

                AuthState.LoggedOut -> Unit
            }
        }
    }
}

@Composable
private fun SeekVisualizationCard() {
    val visualization = com.wonderlandkid.biliaudio.ui.rememberAppContainer().seekVisualization
    val selected by visualization.style.collectAsStateWithLifecycle()
    SettingsCard {
        BiliGroupHeader(
            icon = Icons.Rounded.GraphicEq,
            title = "播放进度条",
            subtitle = "均可点按或拖动跳转",
        )
        SeekStyle.entries.forEach { style ->
            val (label, description) = when (style) {
                SeekStyle.LOUDNESS -> "整曲响度" to "按时间显示本地和已缓存歌曲的响度，未缓存时显示装饰波形"
                SeekStyle.LIVE -> "实时频谱" to "随当前声音变化，从低频到高频排列"
                SeekStyle.WAVE -> "波浪进度条" to "已播放部分随播放起伏，暂停时变为直线"
            }
            BiliGroupItem(
                title = label,
                subtitle = description,
                onClick = { visualization.setStyle(style) },
                trailing = { RadioButton(selected = style == selected, onClick = null) },
            )
        }
    }
}

/** 音质单选。 */
@Composable
private fun AudioQualityCard(
    selected: AudioQualityPreference,
    onSelect: (AudioQualityPreference) -> Unit,
) {
    SettingsCard {
        BiliGroupHeader(
            icon = Icons.Rounded.GraphicEq,
            title = "音质",
            subtitle = "在线播放和缓存使用的音频档位",
        )
        AudioQualityPreference.entries.forEachIndexed { index, preference ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable { onSelect(preference) }
                    .padding(horizontal = Spacing.xs, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = preference.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (preference == selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(
                        text = qualityDescription(preference),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RadioButton(
                    selected = preference == selected,
                    onClick = { onSelect(preference) },
                )
            }
            if (index != AudioQualityPreference.entries.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

private fun qualityDescription(preference: AudioQualityPreference): String = when (preference) {
    AudioQualityPreference.AUTO -> "优先使用最高可用的普通音质"
    AudioQualityPreference.HI_RES -> "视频和账号支持时使用无损音轨，流量较大"
    AudioQualityPreference.HIGH -> "192K，普通音质中最高，流量较大"
    AudioQualityPreference.MEDIUM -> "132K，音质与流量平衡"
    AudioQualityPreference.LOW -> "64K，流量最小，适合移动网络"
}

/** 深色模式单选：跟随系统 / 浅色 / 深色。 */
@Composable
private fun DarkThemeCard(
    darkTheme: Boolean?,
    onSelect: (Boolean?) -> Unit,
) {
    val options = listOf(
        Triple("跟随系统", null, "与手机系统的深色模式保持一致"),
        Triple("浅色", false, "始终使用浅色主题"),
        Triple("深色", true, "始终使用深色主题"),
    )
    SettingsCard {
        BiliGroupHeader(
            icon = Icons.Rounded.DarkMode,
            title = "深色模式",
            subtitle = "跟随系统或固定主题",
        )
        options.forEachIndexed { index, option ->
            val (label, value, description) = option
            val selected = darkTheme == value
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable { onSelect(value) }
                    .padding(horizontal = Spacing.xs, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RadioButton(
                    selected = selected,
                    onClick = { onSelect(value) },
                )
            }
            if (index != options.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 备份与恢复
// ---------------------------------------------------------------------------

/** 音乐库备份卡片：整库导出/恢复 + 单分享文件导入，动作行整行可点。 */
@Composable
private fun BackupRestoreCard(
    isExportingTree: Boolean,
    isImportingTree: Boolean,
    lastAutoBackupAt: Long?,
    onImportShareClick: () -> Unit,
    onExportTreeClick: () -> Unit,
    onImportTreeClick: () -> Unit,
) {
    val busy = isExportingTree || isImportingTree
    BiliGroup(contentPadding = PaddingValues(vertical = Spacing.sm)) {
        BiliGroupHeader(
            icon = Icons.Rounded.Backup,
            modifier = Modifier.padding(horizontal = BiliLayout.groupItemHorizontal),
            title = "音乐库备份",
            subtitle = "导出专辑、分曲、封面和设置，或从备份恢复",
        )
        SettingsActionRow(
            icon = Icons.Rounded.Save,
            title = "导出到文件夹",
            description = "选择目标文件夹，同名文件会覆盖",
            enabled = !busy,
            busy = isExportingTree,
            busyText = "导出中…",
            onClick = onExportTreeClick,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        SettingsActionRow(
            icon = Icons.Rounded.FolderOpen,
            title = "从备份文件夹恢复",
            description = "选择本应用导出的备份文件夹",
            enabled = !busy,
            busy = isImportingTree,
            busyText = "导入中…",
            onClick = onImportTreeClick,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        BiliNavigationRow(
            icon = Icons.Rounded.FileUpload,
            title = "导入分享文件",
            subtitle = "导入单专辑或分割点 JSON",
            onClick = onImportShareClick,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // ---- 上次自动备份 ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BiliLayout.groupItemHorizontal, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "上次自动备份",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = lastAutoBackupAt?.let { formatBackupTime(it) } ?: "暂无自动备份",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            text = "覆盖恢复前自动备份当前音乐库，保留最近 10 份；覆盖时会应用备份中的音质、深色模式和诊断日志设置。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(start = BiliLayout.groupItemHorizontal, end = BiliLayout.groupItemHorizontal, bottom = Spacing.sm),
        )
    }
}

/** 首屏顶部槽位仅首次进入播放入场；滚出后重新组合返回 null，直接显示。 */
@Composable
private fun rememberFirstScreenEntranceOrder(
    order: Int,
    played: MutableSet<Int>,
): Int? = remember { if (played.add(order)) order else null }

/** 设置页条目统一水平内边距（页头 [BiliPageHeader] 自带 Spacing.lg）；默认无入场动效。 */
@Composable
private fun SettingsPadded(
    entranceOrder: Int? = null,
    content: @Composable () -> Unit,
) {
    val baseModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = BiliLayout.pageHorizontal)
    Box(
        modifier = if (entranceOrder != null) {
            baseModifier.entrance(order = entranceOrder)
        } else {
            baseModifier
        },
    ) {
        content()
    }
}

/** 统一的「图标 + 标题 + 说明」整行动作；忙碌时尾部显示进度。 */
@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
    busyText: String = "处理中…",
) {
    BiliGroupItem(
        title = title,
        subtitle = description,
        onClick = onClick,
        enabled = enabled && !busy,
        leading = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(BiliLayout.leadingIconSize),
            )
        },
        trailing = {
            if (busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = busyText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(BiliLayout.navigationArrowSize),
                )
            }
        },
    )
}

/** 目录导入模式单选项（AlertDialog 内）。 */
@Composable
private fun TreeImportModeOption(
    label: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
    isDanger: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onSelect)
            .padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isDanger) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 自动备份时间展示：yyyy-MM-dd HH:mm */
private fun formatBackupTime(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

// ---------------------------------------------------------------------------
// 诊断与维护
// ---------------------------------------------------------------------------

/** 「记录诊断日志」开关：关闭后 Diag 不再记录/打印（立即生效并持久化）。 */
@Composable
private fun DiagnosticsToggleCard(
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = "记录诊断日志",
            subtitle = if (enabled) {
                "记录播放、网络和导入等诊断信息"
            } else {
                "已关闭，历史日志仍可查看和导出"
            },
            onClick = { onCheckedChange(!enabled) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = enabled,
                    onCheckedChange = onCheckedChange,
                )
            },
        )
    }
}

/** 「诊断日志」入口卡片：显示最近日志行数，点击进入诊断日志页。 */
@Composable
private fun UserDataBackupCard(
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            BiliGroupHeader(
                icon = Icons.Rounded.Backup,
                title = "歌单与听歌统计备份",
                subtitle = "独立 JSON，不含音乐库专辑/分曲/封面/缓存",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                ) { Text("导出") }
                androidx.compose.material3.Button(
                    onClick = onImport,
                    modifier = Modifier.weight(1f),
                ) { Text("导入") }
            }
        }
    }
}

private fun buildUserDataFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    return "biliaudio-user-data-$stamp.json"
}

@Composable
private fun SettingsNavigationCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    detail: String? = null,
) {
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliNavigationRow(
            icon = icon,
            title = title,
            subtitle = subtitle,
            detail = detail,
            onClick = onClick,
        )
    }
}
