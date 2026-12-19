package com.wonderlandkid.biliaudio.ui.navigation

import android.app.Activity
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.album.AlbumDetailScreen
import com.wonderlandkid.biliaudio.ui.album.MultiPageTrackEditorScreen
import com.wonderlandkid.biliaudio.ui.album.SplitEditorScreen
import com.wonderlandkid.biliaudio.ui.components.BiliBottomBar
import com.wonderlandkid.biliaudio.ui.components.MainTab
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.ui.home.HomeScreen
import com.wonderlandkid.biliaudio.ui.home.RecentAlbumsScreen
import com.wonderlandkid.biliaudio.ui.imports.ArchiveImportScreen
import com.wonderlandkid.biliaudio.ui.imports.ImportReviewScreen
import com.wonderlandkid.biliaudio.ui.imports.ImportReviewSource
import com.wonderlandkid.biliaudio.ui.imports.ImportScreen
import com.wonderlandkid.biliaudio.ui.imports.importViewModel
import com.wonderlandkid.biliaudio.ui.layers.AppLayerHost
import com.wonderlandkid.biliaudio.ui.layers.PlayerSurfaceLayer
import com.wonderlandkid.biliaudio.ui.library.ArtistDetailScreen
import com.wonderlandkid.biliaudio.ui.library.LibraryScreen
import com.wonderlandkid.biliaudio.ui.login.LoginScreen
import com.wonderlandkid.biliaudio.ui.lyrics.AlbumLyricsImportScreen
import com.wonderlandkid.biliaudio.ui.lyrics.LyricsManagementScreen
import com.wonderlandkid.biliaudio.ui.player.PlayerPage
import com.wonderlandkid.biliaudio.ui.playlist.PlaylistDetailScreen
import com.wonderlandkid.biliaudio.ui.playlist.PlaylistsScreen
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.settings.CacheManagementScreen
import com.wonderlandkid.biliaudio.ui.settings.DiagnosticsScreen
import com.wonderlandkid.biliaudio.ui.settings.LoudnessPage
import com.wonderlandkid.biliaudio.ui.settings.LoudnessScreen
import com.wonderlandkid.biliaudio.ui.settings.SettingsScreen
import com.wonderlandkid.biliaudio.ui.stats.StatsScreen
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.util.Diag
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * 根 Tab 列表的迷你条留白（稳定值）：只要当前有播放曲目就保持固定高度，
 * 不随「目标路由是否显示迷你条」变化——否则离开根 Tab 的瞬间旧页 inset 归零，
 * 列表在底部会 clamp 向下跳（设置→缓存管理等页面切换的「拽一下」根因）。
 */
internal val LocalMiniPlayerContentInset = compositionLocalOf { 0.dp }

/** 详情页 Page 的迷你条留白（路由相关）：只有当前目的地会显示迷你条时才预留。 */
internal val LocalPageMiniInset = compositionLocalOf { 0.dp }

private val MiniPlayerOnlyRoutes = setOf(
    Routes.ALBUM,
    Routes.SPLIT_EDITOR,
    Routes.PLAYLIST_DETAIL,
    Routes.STATS,
    Routes.RECENT_ALBUMS,
)

/**
 * 应用导航壳：NavHost + 播放器图层 + 迷你条 inset。
 * 页面转场/手势/insets 约定见 docs/MOTION.md 与 docs/UI_ARCHITECTURE.md。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val container = rememberAppContainer()
    val playbackState by container.playbackController.state.collectAsStateWithLifecycle()

    val showChrome = currentRoute in RootTabRoutes
    val showMiniPlayerOnly = currentRoute in MiniPlayerOnlyRoutes
    val showMiniPlayer = showChrome || showMiniPlayerOnly

    val hazeState = rememberHazeState()
    val scope = rememberCoroutineScope()

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    // 维测：底栏实测高度变化（只在真正变化时记一条，避免每帧刷屏）。
    fun onBottomBarHeightMeasured(px: Int) {
        if (px > bottomBarHeightPx) {
            if (px - bottomBarHeightPx > 2) {
                Diag.log(
                    DiagTag.SHELL,
                    "bottomBar height=${px}px (was ${bottomBarHeightPx}px)",
                )
            }
            bottomBarHeightPx = px
        }
    }
    // 非 Tab 页面没有底部导航时，迷你条平滑下移到系统手势区上方，而不是瞬间掉落
    val systemBottomInset = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    // 下拉关闭热区从状态栏下方开始：贴顶的 48dp 会被系统通知栏手势吃掉，这就是之前「下拉没反应」的根因。
    val statusBarInset = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()
    val animatedMiniBottomPadding: Dp by animateDpAsState(
        targetValue = if (showChrome) {
            with(density) { bottomBarHeightPx.toDp() } + systemBottomInset
        } else {
            systemBottomInset
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = 400f),
        label = "miniBottomPadding",
    )
    // spring 不能出现过冲：padding 为负会直接抛 IllegalArgumentException（真机 v0.8.3 闪退根因）
    val miniBottomPadding: Dp = animatedMiniBottomPadding.coerceAtLeast(0.dp)

    val scrollState = rememberRootTabScrollState(
        navController = navController,
        currentRoute = currentRoute,
        scope = scope,
    )

    // ---------------- 播放页连续展开状态 ----------------
    var playerOpenTarget by rememberSaveable { mutableStateOf(false) }
    // 收起时记住当前页，重新拉起时恢复同一页。
    var playerPage by rememberSaveable { mutableStateOf(PlayerPage.Cover) }
    val surface = rememberPlayerSurfaceState(
        scope = scope,
        screenHeightPx = screenHeightPx,
        onOpenTargetChanged = { playerOpenTarget = it },
    )
    val playerDragModifier = Modifier.playerDrag(surface = surface, page = playerPage)
    val pointerWatcher = Modifier.playerSurfaceEffects(
        surface = surface,
        currentRoute = currentRoute,
        showMiniPlayer = showMiniPlayer,
        isTrackMissing = { playbackState.currentTrack == null },
    )

    val currentTab = when (currentRoute) {
        Routes.HOME -> MainTab.HOME
        Routes.LIBRARY -> MainTab.LIBRARY
        else -> MainTab.SETTINGS
    }

    fun switchTab(tab: MainTab) {
        Diag.log(
            DiagTag.SHELL,
            "tab switch ${currentRoute ?: "?"} → $tab progress=${diagProgress(surface.progress)}",
        )
        // 播放页正在展开/收起时切 Tab：先收起，避免留下半展开的 morph 覆盖层。
        if (surface.progress > 0.001f) surface.animateTo(false, source = "switchTab")
        val route = when (tab) {
            MainTab.HOME -> Routes.HOME
            MainTab.LIBRARY -> Routes.LIBRARY
            MainTab.SETTINGS -> Routes.SETTINGS
        }
        if (route == currentRoute) return
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    /** 导入成功后直接进入专辑详情：用一次 navigate + popUpTo 收掉导入页，避免先 pop 再 push 的双转场。 */
    fun openImportedAlbum(albumId: Long) {
        Diag.log(DiagTag.SHELL, "open imported album=$albumId from=${navController.currentDestination?.route}")
        navController.navigate(Routes.album(albumId)) {
            popUpTo(Routes.IMPORT) { inclusive = true }
            launchSingleTop = true
        }
    }

    // 全局底部安全区：
    // - 迷你条可见时，所有页面内容整体抬到毛玻璃上方，避免最后一项被盖住；
    // - 键盘弹出时改用 IME inset，不再叠加迷你条高度（此时迷你条本身被键盘遮住）。
    val imeVisible = WindowInsets.isImeVisible
    // 不要跟随展开进度移除 mini 内容 inset：如果拖到 16% 突然少一块底部 padding，
    // 正在拖动的设置/音乐库会重新布局，正是底栏区域「按钮没了/遮罩还在」抖动的来源。
    // inset 在播放页完全铺满前保持不变（被 player 覆盖时不可见），关闭时也不会跳。
    // 根 Tab 列表的留白只看「有没有曲目 + 键盘」，不随目标路由变化：
    // 路由变化时若立刻归零，正在滑出的根 Tab 列表会在底部 clamp，产生向下跳一下的观感。
    val miniPlayerContentInset = if (
        playbackState.currentTrack != null &&
        !imeVisible
    ) {
        BiliLayout.miniPlayerContentInset
    } else {
        0.dp
    }
    // 详情页 Page 的留白仍跟路由走：不显示迷你条的详情页（缓存管理/诊断/登录等）不预留。
    val pageMiniInset = if (
        showMiniPlayer &&
        playbackState.currentTrack != null &&
        !imeVisible
    ) {
        BiliLayout.miniPlayerContentInset
    } else {
        0.dp
    }
    // 维测：键盘/迷你条 inset 状态变化（排查底部留白、页面跳动/被遮挡问题）。
    LaunchedEffect(imeVisible, showMiniPlayer) {
        Diag.log(
            DiagTag.SHELL,
            "chrome ime=$imeVisible showMiniPlayer=$showMiniPlayer " +
                "rootInset=${miniPlayerContentInset.value}dp pageInset=${pageMiniInset.value}dp " +
                "progress=${diagProgress(surface.progress)}",
        )
    }

    // 最终架构：不再使用 Scaffold。insets 由 AppNavHost 统一计算，
    // Content 只负责 NavHost，所有 chrome 都由 AppLayerHost 的图层绘制。
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val barHeightDp = with(density) { bottomBarHeightPx.toDp() }
    // 全局 Content 只预留系统导航 inset；根 Tab 的底栏空间由 Tab 页面自己预留。
    // 这样底栏在详情页收起时不会改变底层根 Tab 的布局。
    val contentBottom = if (imeVisible) maxOf(imeBottom, systemBottomInset) else systemBottomInset
    // 根 Tab 内容只预留底栏高度（不额外预留迷你条）：页面内容要能从迷你条后面滚过去，
    // 胶囊四角才能透出下面的内容（否则内容会在胶囊上沿被裁出一条平线，看起来像矩形色块）。
    // 迷你条高度改由各根页面列表的 contentPadding 处理（见 HomeScreen/LibraryScreen/SettingsScreen），
    // 保证滚到底时最后一项仍能停在迷你条上方。
    val tabBottomExtra = barHeightDp

    AppLayerHost(modifier = pointerWatcher) {
        CompositionLocalProvider(
            LocalMiniPlayerContentInset provides miniPlayerContentInset,
            LocalPageMiniInset provides pageMiniInset,
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState)
                    .padding(
                        start = safeInsets.calculateStartPadding(layoutDirection),
                        end = safeInsets.calculateEndPadding(layoutDirection),
                        top = safeInsets.calculateTopPadding(),
                    )
                    // v0.77.0：edge-to-edge 下 adjustResize 不再自动缩窗，键盘只会覆盖内容。
                    // 系统导航 inset 固定预留，键盘高度交给 imePadding 处理（两者不叠加）。
                    .padding(bottom = systemBottomInset)
                    .imePadding(),
                // 层级页面统一 push/pop：整页从右侧进入，退出向左 1/4 视差；返回严格反向。
                // 一级 Tab 自身无转场（见各 composable 的 None），所以底层不会“往右撤”或缩小。
                enterTransition = { slideInFromRight() },
                exitTransition = { slideOutToLeft() },
                popEnterTransition = { slideInFromLeft() },
                popExitTransition = { slideOutToRight() },
                // 预测式返回（预输入）只做“无变化”预览：手势滑动过程中页面不动，
                // 真正完成返回后才走普通 pop 转场；取消手势不会看到页面已经退了一半。
                predictivePopEnterTransition = { EnterTransition.None },
                predictivePopExitTransition = { ExitTransition.None },
            ) {
                // ---------------- Tabs（按 Tab 顺序左右滑动） ----------------
                rootTabRoutes(
                    navController = navController,
                    scrollState = scrollState,
                    contentBottom = tabBottomExtra,
                    currentTab = currentTab,
                    onSelectTab = { switchTab(it) },
                    onHeightMeasured = { px -> onBottomBarHeightMeasured(px) },
                )

                // ---------------- 艺术家 / 专辑 / 分曲 / 导入 / 设置详情 ----------------
                albumRoutes(navController)
                importRoutes(navController, onImported = ::openImportedAlbum)
                settingsDetailRoutes(navController)
                playlistAndStatsRoutes(navController)
            }

            // 持久 chrome 层：播放器/迷你条由 AppLayerHost 统一绘制；底栏属于根 Tab 页面自身。
            PlayerSurfaceLayer(
                visible = showMiniPlayer || surface.progress > 0f,
                hasTrack = playbackState.currentTrack != null,
                isPlaying = playbackState.isPlaying,
                playerProgress = surface.progress,
                playerPage = playerPage,
                onPageChanged = { playerPage = it },
                onDragTravelChanged = { surface.dragTravelPx = it },
                miniBottomPadding = miniBottomPadding,
                statusBarInset = statusBarInset,
                bottomInset = systemBottomInset,
                compactDragModifier = if (surface.progress < 1f || surface.dragging) {
                    playerDragModifier
                } else {
                    Modifier
                },
                dragModifier = playerDragModifier,
                onClick = { surface.animateTo(true, source = "click") },
                hazeState = hazeState,
                onClose = { surface.animateTo(false, source = "back") },
            )

            // 平级 Tab 的返回：第一次提示，2 秒内连续第二次才真正退出应用。
            val context = LocalContext.current
            var lastBackAt by remember { mutableLongStateOf(0L) }
            val isTabRoot = currentRoute in RootTabRoutes &&
                surface.progress == 0f &&
                !WindowInsets.isImeVisible
            BackHandler(enabled = isTabRoot) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBackAt in 1..2_000L) {
                    Diag.log(DiagTag.SHELL, "back: root tab double-back → exit app")
                    (context as? Activity)?.finish()
                } else {
                    lastBackAt = now
                    Diag.log(DiagTag.SHELL, "back: root tab first press → exit hint")
                    Toast.makeText(context, "再返回一次退出应用", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 导航目的地注册（全部集中在本文件；按业务分组，避免 AppNavHost 单体过长）
// ---------------------------------------------------------------------------

private fun NavGraphBuilder.rootTabRoutes(
    navController: NavController,
    scrollState: RootTabScrollState,
    contentBottom: Dp,
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onHeightMeasured: (Int) -> Unit,
) {
    fun tab(route: String, content: @Composable () -> Unit) {
        composable(
            route,
            enterTransition = { tabEnterTransition() },
            exitTransition = { tabExitTransition() },
            popEnterTransition = { tabPopEnterTransition() },
            popExitTransition = { ExitTransition.None },
        ) {
            Page(applyMiniInset = false) {
                RootTabPage(
                    contentBottom = contentBottom,
                    currentTab = currentTab,
                    onSelect = onSelectTab,
                    onHeightMeasured = onHeightMeasured,
                    content = content,
                )
            }
        }
    }

    tab(Routes.HOME) {
        HomeScreen(
            listState = scrollState.homeListState,
            onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
            onOpenLogin = { navController.navigate(Routes.LOGIN) },
            onOpenImport = { navController.navigate(Routes.IMPORT) },
            onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) },
            onOpenPlaylist = { playlistId ->
                navController.navigate(Routes.playlist(playlistId))
            },
            onOpenStats = { navController.navigate(Routes.STATS) },
            onOpenRecentAlbums = { navController.navigate(Routes.RECENT_ALBUMS) },
        )
    }
    tab(Routes.LIBRARY) {
        LibraryScreen(
            songsListState = scrollState.librarySongsListState,
            albumsGridState = scrollState.libraryAlbumsGridState,
            artistsListState = scrollState.libraryArtistsListState,
            onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
            onOpenArtist = { artistName -> navController.navigate(Routes.artist(artistName)) },
        )
    }
    tab(Routes.SETTINGS) {
        SettingsScreen(
            onOpenLogin = { navController.navigate(Routes.LOGIN) },
            onOpenBackupImport = { navController.navigate(Routes.IMPORT_ARCHIVE) },
            onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
            onOpenLyricsManagement = { navController.navigate(Routes.LYRICS_MANAGEMENT) },
            onOpenCacheManagement = { navController.navigate(Routes.CACHE_MANAGEMENT) },
            onOpenLoudness = { navController.navigate(LoudnessPage.Home.route) },
            listState = scrollState.settingsListState,
        )
    }
}

private fun NavGraphBuilder.albumRoutes(navController: NavController) {
    composable(
        route = Routes.ARTIST,
        arguments = listOf(navArgument(Routes.ARG_ARTIST_NAME) { type = NavType.StringType }),
    ) { entry ->
        val artistName = entry.arguments?.getString(Routes.ARG_ARTIST_NAME).orEmpty()
        Page {
            ArtistDetailScreen(
                artistName = android.net.Uri.decode(artistName),
                onBack = { navController.popBackStack() },
                onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
            )
        }
    }
    composable(
        route = Routes.ALBUM,
        arguments = listOf(navArgument(Routes.ARG_ALBUM_ID) { type = NavType.LongType }),
    ) { entry ->
        val albumId = entry.arguments?.getLong(Routes.ARG_ALBUM_ID) ?: 0L
        Page {
            AlbumDetailScreen(
                albumId = albumId,
                onBack = { navController.popBackStack() },
                onImportAlbumLyrics = { id -> navController.navigate(Routes.albumLyrics(id)) },
                onOpenSplitEditor = { id -> navController.navigate(Routes.splitEditor(id)) },
                onOpenTrackNameEditor = { id ->
                    navController.navigate(Routes.multiPageTrackEditor(id))
                },
            )
        }
    }
    composable(
        route = Routes.SPLIT_EDITOR,
        arguments = listOf(navArgument(Routes.ARG_ALBUM_ID) { type = NavType.LongType }),
    ) { entry ->
        val albumId = entry.arguments?.getLong(Routes.ARG_ALBUM_ID) ?: 0L
        Page {
            SplitEditorScreen(
                albumId = albumId,
                onBack = { navController.popBackStack() },
            )
        }
    }
    composable(
        route = Routes.MULTI_PAGE_TRACK_EDITOR,
        arguments = listOf(navArgument(Routes.ARG_ALBUM_ID) { type = NavType.LongType }),
    ) { entry ->
        val albumId = entry.arguments?.getLong(Routes.ARG_ALBUM_ID) ?: 0L
        Page {
            MultiPageTrackEditorScreen(
                albumId = albumId,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

private fun NavGraphBuilder.importRoutes(
    navController: NavController,
    onImported: (Long) -> Unit,
) {
    composable(Routes.IMPORT) {
        Page {
            ImportScreen(
                onBack = { navController.popBackStack() },
                onOpenReview = { source ->
                    navController.navigate(Routes.importReview(source.name)) { launchSingleTop = true }
                },
                onImported = onImported,
            )
        }
    }
    composable(
        route = Routes.IMPORT_REVIEW,
        arguments = listOf(navArgument(Routes.ARG_IMPORT_SOURCE) { type = NavType.StringType }),
    ) { entry ->
        val sourceName = entry.arguments?.getString(Routes.ARG_IMPORT_SOURCE)
        val source = ImportReviewSource.entries.firstOrNull { it.name == sourceName } ?: ImportReviewSource.BV
        val importer = remember(entry) { navController.getBackStackEntry(Routes.IMPORT) }
        Page {
            ImportReviewScreen(
                source = source,
                viewModel = importViewModel(importer),
                onBack = { navController.popBackStack() },
                onImported = onImported,
            )
        }
    }
    composable(Routes.IMPORT_ARCHIVE) {
        Page { ArchiveImportScreen(onBack = { navController.popBackStack() }) }
    }
    composable(
        route = Routes.ALBUM_LYRICS,
        arguments = listOf(navArgument(Routes.ARG_ALBUM_ID) { type = NavType.LongType }),
    ) { entry ->
        val albumId = entry.arguments?.getLong(Routes.ARG_ALBUM_ID) ?: 0L
        Page { AlbumLyricsImportScreen(albumId, onBack = { navController.popBackStack() }) }
    }
}

private fun NavGraphBuilder.settingsDetailRoutes(navController: NavController) {
    composable(Routes.DIAGNOSTICS) {
        Page {
            DiagnosticsScreen(onBack = { navController.popBackStack() })
        }
    }
    composable(Routes.LYRICS_MANAGEMENT) {
        Page { LyricsManagementScreen(onBack = { navController.popBackStack() }) }
    }
    LoudnessPage.entries.forEach { page ->
        composable(page.route) {
            Page {
                LoudnessScreen(
                    page,
                    onBack = { navController.popBackStack() },
                    open = { navController.navigate(it.route) },
                    logs = { navController.navigate(Routes.DIAGNOSTICS) },
                )
            }
        }
    }
    composable(Routes.CACHE_MANAGEMENT) {
        Page {
            CacheManagementScreen(onBack = { navController.popBackStack() })
        }
    }
    composable(Routes.LOGIN) {
        Page {
            LoginScreen(
                onBack = { navController.popBackStack() },
                onLoggedIn = { navController.popBackStack() },
            )
        }
    }
}

private fun NavGraphBuilder.playlistAndStatsRoutes(navController: NavController) {
    composable(Routes.PLAYLISTS) {
        Page {
            PlaylistsScreen(
                onBack = { navController.popBackStack() },
                onOpenPlaylist = { playlistId ->
                    navController.navigate(Routes.playlist(playlistId))
                },
            )
        }
    }
    composable(
        route = Routes.PLAYLIST_DETAIL,
        arguments = listOf(
            navArgument(Routes.ARG_PLAYLIST_ID) { type = NavType.LongType },
        ),
    ) { entry ->
        val playlistId = entry.arguments?.getLong(Routes.ARG_PLAYLIST_ID) ?: 0L
        Page {
            PlaylistDetailScreen(
                playlistId = playlistId,
                onBack = { navController.popBackStack() },
            )
        }
    }
    composable(Routes.STATS) {
        Page {
            StatsScreen(
                onBack = { navController.popBackStack() },
                onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
            )
        }
    }
    composable(Routes.RECENT_ALBUMS) {
        Page {
            RecentAlbumsScreen(
                onBack = { navController.popBackStack() },
                onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
            )
        }
    }
}

/**
 * 每个导航目的地都包一层不透明 Surface：左右滑动转场时两个页面是「实体」，
 * 避免透明背景导致两页内容叠加透视。
 */
@Composable
private fun Page(
    modifier: Modifier = Modifier,
    applyMiniInset: Boolean = true,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (applyMiniInset) {
                        Modifier.padding(bottom = LocalPageMiniInset.current)
                    } else {
                        Modifier
                    },
                ),
        ) {
            content()
        }
    }
}

/** 根 Tab 的页面壳：底栏属于页面自身，页面转场时和内容一起滑走，不单独消失。 */
@Composable
private fun RootTabPage(
    contentBottom: Dp,
    currentTab: MainTab,
    onSelect: (MainTab) -> Unit,
    onHeightMeasured: (Int) -> Unit,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 底栏高度由 RootTabPage 自己预留（键盘高度由上层 imePadding 统一处理）。

                .padding(bottom = contentBottom),
        ) {
            content()
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { onHeightMeasured(it.height) },
        ) {
            BiliBottomBar(
                current = currentTab,
                onSelect = onSelect,
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
        }
    }
}
