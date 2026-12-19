package com.wonderlandkid.biliaudio.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.components.BiliNavigationRow
import com.wonderlandkid.biliaudio.ui.components.BiliPageHeader
import com.wonderlandkid.biliaudio.ui.navigation.LocalMiniPlayerContentInset
import com.wonderlandkid.biliaudio.ui.template.BiliSnackbarHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.entrance
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
            settingsAccountSection(
                authState = authState,
                onOpenLogin = onOpenLogin,
                onLogoutClick = { showLogoutDialog = true },
            )
            settingsPlaybackSection(
                audioQuality = settings.audioQuality,
                firstScreenEntrance = firstScreenEntrance,
                onSelectAudioQuality = viewModel::setAudioQuality,
                onOpenLoudness = onOpenLoudness,
            )
            if (hasDesktopLyrics) {
                settingsDesktopLyricsSection(
                    enabled = settings.desktopLyricsEnabled,
                    locked = settings.desktopLyricsLocked,
                    appearance = desktopLyricsAppearance,
                    permissionGranted = overlayPermissionGranted,
                    awaitingPermission = pendingOverlayPermission,
                    actions = DesktopLyricsSectionActions(
                        onToggleEnabled = {
                            when {
                                settings.desktopLyricsEnabled -> viewModel.setDesktopLyricsEnabled(false)
                                overlayPermissionGranted -> viewModel.setDesktopLyricsEnabled(true)
                                else -> requestOverlayPermission()
                            }
                        },
                        onRequestPermission = ::requestOverlayPermission,
                        onLockChange = viewModel::setDesktopLyricsLocked,
                        onResetPosition = viewModel::resetDesktopLyricsPosition,
                        onBackgroundChange = viewModel::setDesktopLyricsBackgroundEnabled,
                        onFixedBackgroundWidthChange = viewModel::setDesktopLyricsFixedBackgroundWidth,
                        onBackgroundCoversTranslationChange = viewModel::setDesktopLyricsBackgroundCoversTranslation,
                    ),
                )
            }
            settingsAppearanceSection(
                darkTheme = settings.darkTheme,
                onSelectDarkTheme = viewModel::setDarkTheme,
            )
            settingsStorageSection(
                onOpenCacheManagement = onOpenCacheManagement,
                onOpenLyricsManagement = onOpenLyricsManagement,
            )
            settingsBackupSection(
                isExportingTree = isExportingTree,
                isImportingTree = isImportingTree,
                lastAutoBackupAt = lastAutoBackupAt,
                onImportShareClick = onOpenBackupImport,
                onExportTreeClick = { treeExportLauncher.launch(null) },
                onImportTreeClick = { treeImportLauncher.launch(null) },
                onExportUserData = { userDataExportLauncher.launch(buildUserDataFileName()) },
                onImportUserData = {
                    userDataImportLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream"),
                    )
                },
            )
            settingsDiagnosticsSection(
                enabled = settings.diagnosticLogsEnabled,
                diagLineCount = diagLineCount,
                onCheckedChange = viewModel::setDiagnosticLogsEnabled,
                onOpenDiagnostics = onOpenDiagnostics,
            )
        }
        BiliSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
            bottomInset = Spacing.lg + LocalMiniPlayerContentInset.current,
        )
    }

    val treeImportUri = pendingTreeImportUri
    if (treeImportUri != null) {
        TreeImportModeDialog(
            mode = treeImportMode,
            onModeChange = { treeImportMode = it },
            onConfirm = {
                pendingTreeImportUri = null
                viewModel.importTreeFromFolder(treeImportUri, treeImportMode)
            },
            onDismiss = { pendingTreeImportUri = null },
        )
    }

    val treeReport = treeImportReport
    if (treeReport != null) {
        TreeImportResultDialog(
            report = treeReport,
            onDismiss = viewModel::dismissTreeImportResult,
        )
    }

    if (showLogoutDialog) {
        LogoutConfirmDialog(
            onConfirm = {
                showLogoutDialog = false
                viewModel.logout()
            },
            onDismiss = { showLogoutDialog = false },
        )
    }
}

// ---------------------------------------------------------------------------
// 组件
// ---------------------------------------------------------------------------

private fun LazyListScope.settingsStorageSection(
    onOpenCacheManagement: () -> Unit,
    onOpenLyricsManagement: () -> Unit,
) {
    item(key = "storage_title", contentType = "section_title") {
        SettingsPadded { BiliGroupSectionTitle("存储") }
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
}

private fun LazyListScope.settingsDiagnosticsSection(
    enabled: Boolean,
    diagLineCount: Int,
    onCheckedChange: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    item(key = "diagnostics_title", contentType = "section_title") {
        SettingsPadded { BiliGroupSectionTitle("诊断与维护") }
    }
    item(key = "diagnostics_toggle", contentType = "diagnostics_toggle") {
        SettingsPadded {
            DiagnosticsToggleCard(
                enabled = enabled,
                onCheckedChange = onCheckedChange,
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

/** 首屏顶部槽位仅首次进入播放入场；滚出后重新组合返回 null，直接显示。 */
@Composable
internal fun rememberFirstScreenEntranceOrder(
    order: Int,
    played: MutableSet<Int>,
): Int? = remember { if (played.add(order)) order else null }

/** 设置页条目统一水平内边距（页头 [BiliPageHeader] 自带 Spacing.lg）；默认无入场动效。 */
@Composable
internal fun SettingsPadded(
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

@Composable
internal fun SettingsNavigationCard(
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
