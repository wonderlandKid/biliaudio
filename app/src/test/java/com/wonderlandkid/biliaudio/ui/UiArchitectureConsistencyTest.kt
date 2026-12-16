package com.wonderlandkid.biliaudio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.wonderlandkid.biliaudio.ui.imports.ImportTab
import java.io.File

/**
 * UI 架构一致性守卫（v0.24.0）。
 *
 * 这些测试不是测像素，而是防止未来页面重新出现“同类组件各写一套”的回归：
 * - 详情页必须使用 BiliDetailScaffold；
 * - 禁止空点击；
 * - 发现页区块必须走 BiliSection/BiliAlbumRow；
 * - 设置卡片首行必须走 BiliGroupHeader；
 * - 详情页由导航容器负责迷你条避让，列表使用常规底部间距。
 */
class UiArchitectureConsistencyTest {

    private val uiRoot: File = listOf(
        File("src/main/java/com/wonderlandkid/biliaudio/ui"),
        File("app/src/main/java/com/wonderlandkid/biliaudio/ui"),
    ).firstOrNull { it.isDirectory }
        ?: error("找不到 ui 源码目录，user.dir=${System.getProperty("user.dir")}")

    private fun source(relativePath: String): String =
        File(uiRoot, relativePath).readText()

    private fun allKotlin(): List<File> =
        uiRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun `no empty onClick handlers`() {
        val offenders = allKotlin().filter { file ->
            val text = file.readText()
            text.contains("onClick = {}") || text.contains("onClick={}")
        }.map { it.relativeTo(uiRoot).path }
        assertTrue("禁止 onClick={{}} 空实现：$offenders", offenders.isEmpty())
    }

    @Test
    fun `detail pages use BiliDetailScaffold`() {
        val detailPages = listOf(
            "album/AlbumDetailScreen.kt",
            "album/SplitEditorScreen.kt",
            "album/MultiPageTrackEditorScreen.kt",
            "library/ArtistDetailScreen.kt",
            "imports/ImportScreen.kt",
            "imports/ImportReviewScreen.kt",
            "login/LoginScreen.kt",
            "settings/DiagnosticsScreen.kt",
            "settings/LoudnessScreen.kt",
            "settings/CacheManagementScreen.kt",
            "lyrics/AlbumLyricsImportScreen.kt",
            "lyrics/LyricsManagementScreen.kt",
            "playlist/PlaylistsScreen.kt",
            "playlist/PlaylistDetailScreen.kt",
            "stats/StatsScreen.kt",
            "home/RecentAlbumsScreen.kt",
        )
        detailPages.forEach { page ->
            assertTrue("$page 必须使用 BiliDetailScaffold", source(page).contains("BiliDetailScaffold("))
        }
    }

    @Test
    fun `home sections use shared templates`() {
        // v0.31.1：回退发现页大胆版式，恢复严格 Material 3 标准页头 + 区块/行模板
        val home = source("home/HomeScreen.kt")
        assertTrue("发现页页头必须使用 BiliPageHeader", home.contains("BiliPageHeader("))
        assertTrue("发现页区块必须使用 BiliSection", home.contains("BiliSection("))
        assertTrue("发现页专辑行必须使用 BiliAlbumRow", home.contains("BiliAlbumRow("))
        assertFalse("发现页不能私有实现 HomeSectionCard", home.contains("private fun HomeSectionCard"))
        assertFalse("发现页不能私有实现 HomeAlbumRow", home.contains("private fun HomeAlbumRow"))
    }

    @Test
    fun `page transitions are defined only in the navigation layer`() {
        // 页面级转场统一由 AppNavHost 决定，页面不得各自发明 enter/exit 转场
        val offenders = allKotlin().filter { file ->
            val relative = file.relativeTo(uiRoot).path
            if (relative.startsWith("navigation/")) return@filter false
            val text = file.readText()
            text.contains("enterTransition") || text.contains("popEnterTransition")
        }.map { it.relativeTo(uiRoot).path }
        assertTrue("页面转场只能在 navigation/AppNavHost.kt 统一定义：$offenders", offenders.isEmpty())
    }

    @Test
    fun `no hardcoded colors outside theme`() {
        // 颜色必须走 MaterialTheme / 主题资源，页面/组件不得硬编码 0xAARRGGBB
        val hexColor = Regex("""Color\(0x""")
        val offenders = allKotlin().filter { file ->
            val relative = file.relativeTo(uiRoot).path
            if (relative.startsWith("theme/")) return@filter false
            hexColor.containsMatchIn(file.readText())
        }.map { it.relativeTo(uiRoot).path }
        assertTrue("页面/组件不得硬编码色值，必须使用 MaterialTheme 语义色：$offenders", offenders.isEmpty())
    }

    @Test
    fun `settings cards use shared header`() {
        val settings = source("settings/SettingsScreen.kt")
        val cards = Regex("""SettingsNavigationCard\s*\(([^)]*)\)""").findAll(settings)
            .map { it.groupValues[1] }.toList()
        for (destination in listOf("Login", "CacheManagement", "LyricsManagement", "Loudness", "Diagnostics")) {
            assertTrue("$destination 必须复用独立跳转卡片", cards.any { "onClick = onOpen$destination," in it })
        }
        val card = settings.substringAfter("private fun SettingsNavigationCard(").substringBefore("\n}")
        assertTrue(card.contains("BiliGroup(contentPadding = PaddingValues(0.dp))"))
        assertTrue(card.contains("BiliNavigationRow("))
        assertTrue("设置卡片首行必须使用 BiliGroupHeader", settings.contains("BiliGroupHeader("))
        assertFalse("设置页不能再私有实现 SettingsHeaderRow", settings.contains("private fun SettingsHeaderRow"))
    }

    @Test
    fun `settings single actions use the whole row`() {
        val settings = source("settings/SettingsScreen.kt")
        assertFalse("备份动作不应再在右侧放「选择文件夹」小按钮", settings.contains("Text(\"选择文件夹\")"))
        assertTrue("导出动作应由整行触发", settings.contains("onClick = onExportTreeClick"))
        assertTrue("恢复动作应由整行触发", settings.contains("onClick = onImportTreeClick"))
        assertTrue("备份卡片使用「音乐库备份」标题", settings.contains("title = \"音乐库备份\""))
    }

    @Test
    fun `import tabs use short entry labels`() {
        assertEquals(
            listOf("BV 号", "搜索", "归档", "本地"),
            ImportTab.entries.map { it.label },
        )
    }

    @Test
    fun `local import accepts album or artist folders`() {
        val screen = source("imports/ImportScreen.kt")
        assertTrue("本地导入应说明可以选艺术家文件夹", screen.contains("包含多张专辑的艺术家文件夹"))
        assertTrue("本地导入结果应支持多张专辑", screen.contains("localImportSummary(result)"))
        assertFalse("按钮不应再限定为选择专辑文件夹", screen.contains("Text(\"选择专辑文件夹\")"))
    }

    @Test
    fun `detail lists leave mini player inset to the navigation shell`() {
        val pages = listOf(
            "home/RecentAlbumsScreen.kt",
            "playlist/PlaylistDetailScreen.kt",
            "stats/StatsScreen.kt",
        )
        val navigation = source("navigation/AppNavHost.kt")
        assertTrue("迷你条留白应由导航容器提供", navigation.contains("padding(bottom = LocalPageMiniInset.current)"))
        pages.forEach { page ->
            val text = source(page)
            assertFalse("$page 不应硬编码 96.dp 底部留白", text.contains("bottom = 96.dp"))
            assertFalse("$page 不应另加固定迷你条高度", text.contains("contentBottomWithMiniPlayer"))
            assertTrue("$page 只使用常规底部间距", text.contains("BiliLayout.pageBottom"))
        }
    }

    @Test
    fun `album and playlist actions require leading icons`() {
        for (path in listOf("album/AlbumDetailScreen.kt", "playlist/PlaylistDetailScreen.kt")) {
            val page = source(path)
            assertFalse("$path 操作菜单应使用带图标的共享组件", page.contains("DropdownMenuItem"))
            assertTrue("$path 应复用响度入口", Regex("""LoudnessMenuItem\s*[(\{]""").containsMatchIn(page))
        }
        val item = source("components/BiliActionMenuItem.kt")
        assertTrue(Regex("""leadingIcon\s*=\s*\{\s*Icon\(icon,""").containsMatchIn(item))
        assertTrue(item.contains("Icons.Rounded.GraphicEq"))
    }

    @Test
    fun `live spectrum stays alive across cover lyrics paging`() {
        val screen = source("player/NowPlayingScreen.kt")
        val body = screen.substringAfter("private fun NowPlayingBody(")
            .substringBefore("private fun NowPlayingHeading(")
        assertTrue(
            "实时频谱必须在分页之外订阅，封面页回收时不能取消",
            body.contains("rememberSeekLevels(state, footerReveal > 0f)"),
        )
        assertTrue("封面页应复用提升后的实时频谱状态", body.contains("levels = levels"))
        val media = screen.substringAfter("private fun NowPlayingMedia(")
            .substringBefore("private fun NowPlayingSeekArea(")
        assertFalse("分页内不能重新订阅实时频谱", media.contains("rememberSeekLevels("))
        val seekArea = screen.substringAfter("private fun NowPlayingSeekArea(")
        assertFalse("进度区不能重新订阅实时频谱", seekArea.contains("rememberSeekLevels("))
    }

    @Test
    fun `stats preview and detail support horizontal swipe switching`() {
        val home = source("home/HomeScreen.kt")
        assertTrue("发现页听歌统计预览卡必须支持左右滑动", home.contains("horizontalSwipeSwitch("))
        assertTrue("预览卡保留按钮切换", home.contains("StatsModeButtons("))
        assertTrue("滑动切换走原持久化回调", home.contains("onModeChange(target)"))
        val stats = source("stats/StatsScreen.kt")
        assertTrue("统计详情内容区必须支持左右滑动", stats.contains("horizontalSwipeSwitch("))
        assertTrue("统计详情保留标签点击切换", stats.contains("BiliContentTabs("))
        val swipe = source("components/HorizontalSwipeSwitch.kt")
        assertTrue("只识别水平拖拽，避免抢占纵向滚动", swipe.contains("awaitHorizontalTouchSlopOrCancellation("))
        assertFalse("不能吞掉点击", swipe.contains("detectTapGestures"))
        assertFalse("统计切换不再使用 StatsFade 交叉淡化", home.contains("StatsFade") || stats.contains("StatsFade"))
        assertFalse("StatsFade 组件应删除，避免死代码", File(uiRoot, "stats/StatsFade.kt").exists())
        val previewBody = home.substringAfter("private fun StatsPreviewSection(")
        assertTrue("统计预览列表使用错峰入场", previewBody.contains("rememberListEntranceModifier("))
        assertTrue("固定口径按钮在列表入场之前，不随列表移动", previewBody.indexOf("StatsModeButtons(") <
            previewBody.indexOf("rememberListEntranceModifier("))
        assertTrue("统计详情榜单使用错峰入场", stats.contains("rememberListEntranceModifier("))
        assertFalse("统计详情移除交叉淡化后标题与 Tab 固定", stats.contains("StatsFade"))
    }

    @Test
    fun `lyrics bottom actions share one theme surface`() {
        val controls = source("player/lyrics/LyricsBottomControls.kt")
        val pane = source("player/lyrics/NowPlayingLyricsPane.kt")
        assertTrue("共享操作表面应定义在 LyricsBottomControls.kt", controls.contains("internal fun LyricsActionSurface("))
        val returnButton = controls.substringAfter("private fun LyricReturnButton(")
        assertTrue("回到当前句复用共享操作表面", returnButton.contains("LyricsActionSurface("))
        assertTrue("共享表面使用主题圆角", controls.contains("MaterialTheme.shapes.medium"))
        assertTrue("共享表面使用主题底色", controls.contains("surfaceContainerHigh"))
        assertTrue("共享表面保留阴影", controls.contains("shadowElevation = 2.dp"))
        assertTrue("三个操作至少 48dp 触控", controls.contains("48.dp"))
        assertFalse("歌词面板不能再私有定义操作表面", pane.contains("fun LyricsActionSurface("))
        assertTrue("歌词来源与偏移继续复用共享表面", pane.split("LyricsActionSurface(").size - 1 >= 2)
    }

    @Test
    fun `covered current track drops theme circle and keeps original equalizer`() {
        val row = source("components/TrackRow.kt")
        assertFalse("有封面当前曲目不应再叠主题色圆形遮罩", row.contains("colorScheme.primary, CircleShape"))
        assertFalse("保留实心柱，不叠加描边", row.contains(".border("))
        assertTrue("封面使用原有播放指示色", row.contains("PlayingIndicator(isPlaying, MaterialTheme.colorScheme.onPrimary)"))
        assertTrue("无封面当前曲目保持主题色指示", row.contains("PlayingIndicator(isPlaying, MaterialTheme.colorScheme.primary)"))
    }

    @Test
    fun `expanded cover swipe opens queue without partial sheet or gesture conflicts`() {
        val screen = source("player/NowPlayingScreen.kt")
        assertTrue("封面页上滑打开当前队列", screen.contains("Modifier.queueSwipeUp("))
        assertTrue("上滑只在完全展开封面页启用", screen.contains("!lyricsPage && expanded &&"))
        assertTrue("分页滑动期间不触发队列上滑", screen.contains("!pagerState.isScrollInProgress"))
        assertTrue("避开顶部下拉热区", screen.contains("statusBarInset + PlayerTopDragZoneHeight"))
        assertTrue("原有队列按钮继续可用", screen.contains("onOpenPlaylist = { onOpenPlaylist(\"button\") }"))
        assertTrue("队列复用现有 ModalBottomSheet", screen.contains("ModalBottomSheet("))
        assertTrue("队列复用现有 PlaylistPanel", screen.contains("PlaylistPanel("))
        assertTrue("上滑打开后立即接受反向拖动", screen.contains("if (playlistOpenSource == \"swipe\") SheetValue.Expanded"))
        assertTrue(
            "队列 Sheet 跳过半展开，只允许 Hidden/Expanded（skipPartiallyExpanded）",
            screen.contains("enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)"),
        )
        val swipe = source("player/PlayerQueueSwipe.kt")
        assertTrue("队列手势只识别纵向拖拽", swipe.contains("awaitVerticalTouchSlopOrCancellation("))
        assertFalse("队列手势不能识别横向拖拽", swipe.contains("awaitHorizontalTouchSlopOrCancellation("))
        val panel = source("player/PlaylistPanel.kt")
        assertTrue("队列面板保留列表滚动", panel.contains("LazyColumn("))
    }
}
