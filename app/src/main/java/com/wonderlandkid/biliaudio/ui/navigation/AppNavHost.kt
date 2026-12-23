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

/** 根 Tab 列表的迷你条留白（稳定值）：不随目标路由变化，避免离开根 Tab 时列表底部 clamp 跳动。 */
internal val LocalMiniPlayerContentInset = compositionLocalOf { 0.dp }

/** 详情页 Page 的迷你条留白（路由相关）：只有当前目的地会显示迷你条时才预留。 */
internal val LocalPageMiniInset = compositionLocalOf { 0.dp }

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
    val playbackState by container.playbackHighlight.collectAsStateWithLifecycle()
    val hasTrack = playbackState.trackId != null

    val showChrome = currentRoute in RootTabRoutes
    val showMiniPlayer = currentRoute in miniPlayerRoutes

    val hazeState = rememberHazeState()
    val scope = rememberCoroutineScope()

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    // 底栏高度只增记变化日志，避免每帧刷屏。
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
    val systemBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 下拉关闭热区从状态栏下方开始，避免贴顶热区被系统通知栏手势截获。
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val animatedMiniBottomPadding: Dp by animateDpAsState(
        targetValue = if (showChrome) {
            with(density) { bottomBarHeightPx.toDp() } + systemBottomInset
        } else {
            systemBottomInset
        },
        animationSpec = spring(dampingRatio = 1f, stiffness = 400f),
        label = "miniBottomPadding",
    )
    // spring 必须临界阻尼：负 padding 会抛 IllegalArgumentException。
    val miniBottomPadding: Dp = animatedMiniBottomPadding.coerceAtLeast(0.dp)

    val scrollState = rememberRootTabScrollState(navController, currentRoute, scope)

    // 收起时记住当前页，重新拉起时恢复同一页。
    var playerPage by rememberSaveable { mutableStateOf(PlayerPage.Cover) }
    val surface = rememberPlayerSurfaceState(scope, screenHeightPx)
    val pointerWatcher = Modifier.playerSurfaceEffects(
        surface = surface,
        currentRoute = currentRoute,
        showMiniPlayer = showMiniPlayer,
        isTrackMissing = { playbackState.trackId == null },
    )

    val currentTab = tabsByRoute[currentRoute] ?: MainTab.SETTINGS

    fun switchTab(tab: MainTab) {
        Diag.log(
            DiagTag.SHELL,
            "tab switch ${currentRoute ?: "?"} → $tab progress=${diagProgress(surface.progress)}",
        )
        // 展开/收起过程中切 Tab 先收起，避免留下半展开的覆盖层。
        if (surface.progress > 0.001f) surface.animateTo(false, source = "switchTab")
        val route = tabsByRoute.entries.first { it.value == tab }.key
        if (route == currentRoute) return
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openPlayerDetail(route: String) {
        val origin = navController.currentBackStackEntry
        if (surface.isSettling || surface.dragging) return
        surface.animateTo(false, source = "playerDetail") {
            if (navController.currentBackStackEntry !== origin) return@animateTo
            val args = origin?.arguments
            val current = when (origin?.destination?.route) {
                Routes.ALBUM -> args?.getLong(Routes.ARG_ALBUM_ID)?.let(Routes::album)
                Routes.ARTIST -> args?.getString(Routes.ARG_ARTIST_NAME)?.let(Routes::artist)
                else -> null
            }
            if (route != current) navController.navigate(route)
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

    // 键盘弹出时由 IME 接管底部安全区。
    val imeVisible = WindowInsets.isImeVisible
    // 根 Tab 内容留白只取决于有无曲目与键盘，不随路由或展开进度变化。
    val miniPlayerContentInset = if (hasTrack && !imeVisible) BiliLayout.miniPlayerContentInset else 0.dp
    // 详情页留白跟迷你条显示路由走。
    val pageMiniInset = if (showMiniPlayer) miniPlayerContentInset else 0.dp
    LaunchedEffect(imeVisible, showMiniPlayer) {
        Diag.log(
            DiagTag.SHELL,
            "chrome ime=$imeVisible showMiniPlayer=$showMiniPlayer " +
                "rootInset=${miniPlayerContentInset.value}dp pageInset=${pageMiniInset.value}dp " +
                "progress=${diagProgress(surface.progress)}",
        )
    }

    // 不使用 Scaffold：insets 在此统一计算，Content 只放 NavHost，chrome 由 AppLayerHost 绘制。
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    // 根 Tab 页面从迷你条后滚过：Content 只预留系统栏，底栏高度由 Tab 页面自身预留；
    // 迷你条留白由各根页面列表的 contentPadding 提供。
    val bottomBarHeight = with(density) { bottomBarHeightPx.toDp() }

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
                    // edge-to-edge 下键盘只会覆盖内容，系统栏固定预留，键盘高度交给 imePadding。
                    .padding(bottom = systemBottomInset)
                    .imePadding(),
                // 层级页面统一 500ms 曲线推入/推出，返回严格反向；Tab 自身无转场。
                enterTransition = { slideInFromRight() },
                exitTransition = { slideOutToLeft() },
                popEnterTransition = { slideInFromLeft() },
                popExitTransition = { slideOutToRight() },
                // 预测式返回不预演，手势完成后才走普通 pop 转场。
                predictivePopEnterTransition = { EnterTransition.None },
                predictivePopExitTransition = { ExitTransition.None },
            ) {
                rootTabRoutes(
                    navController = navController,
                    scrollState = scrollState,
                    bottomBarHeight = bottomBarHeight,
                    currentTab = currentTab,
                    onSelectTab = { switchTab(it) },
                    onHeightMeasured = { px -> onBottomBarHeightMeasured(px) },
                )

                albumRoutes(navController)
                importRoutes(navController, onImported = ::openImportedAlbum)
                settingsDetailRoutes(navController)
                playlistAndStatsRoutes(navController)
            }

            // 持久 chrome 层：播放器/迷你条由 AppLayerHost 统一绘制；底栏属于根 Tab 页面自身。
            PlayerSurfaceLayer(
                surface = surface,
                visible = showMiniPlayer || surface.progress > 0f,
                hasTrack = hasTrack,
                isPlaying = playbackState.isPlaying,
                playerPage = playerPage,
                onPageChanged = { playerPage = it },
                onOpenArtist = { openPlayerDetail(Routes.artist(it)) },
                onOpenAlbum = { openPlayerDetail(Routes.album(it)) },
                miniBottomPadding = miniBottomPadding,
                statusBarInset = statusBarInset,
                bottomInset = systemBottomInset,
                hazeState = hazeState,
            )

            RootTabBackHandler(currentRoute = currentRoute, surface = surface)
        }
    }
}

// 导航目的地注册（集中在本文件；按业务分组，避免 AppNavHost 单体过长）

private fun NavGraphBuilder.appPage(route: String, content: @Composable () -> Unit) {
    composable(route) { Page { content() } }
}

private fun NavGraphBuilder.albumIdPage(route: String, content: @Composable (Long) -> Unit) {
    composable(
        route = route,
        arguments = listOf(navArgument(Routes.ARG_ALBUM_ID) { type = NavType.LongType }),
    ) { entry ->
        val albumId = entry.arguments?.getLong(Routes.ARG_ALBUM_ID) ?: 0L
        Page { content(albumId) }
    }
}

private fun NavGraphBuilder.rootTabRoutes(
    navController: NavController,
    scrollState: RootTabScrollState,
    bottomBarHeight: Dp,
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
                    bottomBarHeight = bottomBarHeight,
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
                artistName = artistName,
                onBack = { navController.popBackStack() },
                onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
            )
        }
    }
    albumIdPage(Routes.ALBUM) { albumId ->
        AlbumDetailScreen(
            albumId = albumId,
            onBack = { navController.popBackStack() },
            onImportAlbumLyrics = { id -> navController.navigate(Routes.albumLyrics(id)) },
            onOpenSplitEditor = { id -> navController.navigate(Routes.splitEditor(id)) },
            onOpenTrackNameEditor = { id -> navController.navigate(Routes.multiPageTrackEditor(id)) },
        )
    }
    albumIdPage(Routes.SPLIT_EDITOR) { albumId ->
        SplitEditorScreen(albumId = albumId, onBack = { navController.popBackStack() })
    }
    albumIdPage(Routes.MULTI_PAGE_TRACK_EDITOR) { albumId ->
        MultiPageTrackEditorScreen(albumId = albumId, onBack = { navController.popBackStack() })
    }
}

private fun NavGraphBuilder.importRoutes(
    navController: NavController,
    onImported: (Long) -> Unit,
) {
    appPage(Routes.IMPORT) {
        ImportScreen(
            onBack = { navController.popBackStack() },
            onOpenReview = { source ->
                navController.navigate(Routes.importReview(source.name)) { launchSingleTop = true }
            },
            onImported = onImported,
        )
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
    appPage(Routes.IMPORT_ARCHIVE) {
        ArchiveImportScreen(onBack = { navController.popBackStack() })
    }
    albumIdPage(Routes.ALBUM_LYRICS) { albumId ->
        AlbumLyricsImportScreen(albumId, onBack = { navController.popBackStack() })
    }
}

private fun NavGraphBuilder.settingsDetailRoutes(navController: NavController) {
    appPage(Routes.DIAGNOSTICS) {
        DiagnosticsScreen(onBack = { navController.popBackStack() })
    }
    appPage(Routes.LYRICS_MANAGEMENT) {
        LyricsManagementScreen(onBack = { navController.popBackStack() })
    }
    LoudnessPage.entries.forEach { loudnessPage ->
        appPage(loudnessPage.route) {
            LoudnessScreen(
                loudnessPage,
                onBack = { navController.popBackStack() },
                open = { navController.navigate(it.route) },
                logs = { navController.navigate(Routes.DIAGNOSTICS) },
            )
        }
    }
    appPage(Routes.CACHE_MANAGEMENT) {
        CacheManagementScreen(onBack = { navController.popBackStack() })
    }
    appPage(Routes.LOGIN) {
        LoginScreen(
            onBack = { navController.popBackStack() },
            onLoggedIn = { navController.popBackStack() },
        )
    }
}

private fun NavGraphBuilder.playlistAndStatsRoutes(navController: NavController) {
    appPage(Routes.PLAYLISTS) {
        PlaylistsScreen(
            onBack = { navController.popBackStack() },
            onOpenPlaylist = { playlistId ->
                navController.navigate(Routes.playlist(playlistId))
            },
        )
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
    appPage(Routes.STATS) {
        StatsScreen(
            onBack = { navController.popBackStack() },
            onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
        )
    }
    appPage(Routes.RECENT_ALBUMS) {
        RecentAlbumsScreen(
            onBack = { navController.popBackStack() },
            onOpenAlbum = { albumId -> navController.navigate(Routes.album(albumId)) },
        )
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
    bottomBarHeight: Dp,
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
                .padding(bottom = bottomBarHeight),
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

/** 根 Tab 返回：第一次提示，2 秒内连续第二次才退出应用。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RootTabBackHandler(currentRoute: String?, surface: PlayerSurfaceState) {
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
