package com.wonderlandkid.biliaudio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.wonderlandkid.biliaudio.ui.imports.ImportTab
import com.wonderlandkid.biliaudio.ui.components.MainTab
import com.wonderlandkid.biliaudio.ui.navigation.Routes
import com.wonderlandkid.biliaudio.ui.navigation.miniPlayerRoutes
import com.wonderlandkid.biliaudio.ui.navigation.tabsByRoute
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

    // 设置首页的分区会拆到独立文件，新增分区也要接受同一组检查。
    private fun settingsSource(): String =
        File(uiRoot, "settings").walkTopDown()
            .filter { it.isFile && it.name.startsWith("Settings") && it.extension == "kt" }
            .sortedBy { it.name }
            .joinToString("\n") { it.readText() }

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
        val settings = settingsSource()
        val cards = Regex("""SettingsNavigationCard\s*\(([^)]*)\)""").findAll(settings)
            .map { it.groupValues[1] }.toList()
        for (destination in listOf("Login", "CacheManagement", "LyricsManagement", "Loudness", "Diagnostics")) {
            assertTrue("$destination 必须复用独立跳转卡片", cards.any { "onClick = onOpen$destination," in it })
        }
        val card = settings.substringAfter("fun SettingsNavigationCard(").substringBefore("\n}")
        assertTrue(card.contains("BiliGroup(contentPadding = PaddingValues(0.dp))"))
        assertTrue(card.contains("BiliNavigationRow("))
        assertTrue("设置卡片首行必须使用 BiliGroupHeader", settings.contains("BiliGroupHeader("))
        assertFalse("设置页不能再私有实现 SettingsHeaderRow", settings.contains("private fun SettingsHeaderRow"))
    }

    @Test
    fun `settings single actions use the whole row`() {
        val settings = settingsSource()
        assertFalse("备份动作不应再在右侧放「选择文件夹」小按钮", settings.contains("Text(\"选择文件夹\")"))
        assertTrue("导出动作应由整行触发", settings.contains("onClick = onExportZipClick"))
        assertTrue("恢复动作应由整行触发", settings.contains("onClick = onImportZipClick"))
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
    fun playbackDestinationsKeepControlsWhileImportAndLoginStayClear() {
        assertEquals(MainTab.entries.toSet(), tabsByRoute.values.toSet())
        assertEquals(MainTab.entries.size, tabsByRoute.size)
        val playable = listOf(Routes.ARTIST, Routes.ALBUM, Routes.PLAYLISTS, Routes.PLAYLIST_DETAIL,
            Routes.STATS, Routes.RECENT_ALBUMS, Routes.SPLIT_EDITOR)
        assertTrue(miniPlayerRoutes.containsAll(tabsByRoute.keys + playable))
        assertFalse(Routes.IMPORT in miniPlayerRoutes || Routes.LOGIN in miniPlayerRoutes)
    }

    @Test
    fun `detail lists leave mini player inset to the navigation shell`() {
        val pages = listOf(
            "home/RecentAlbumsScreen.kt",
            "library/ArtistDetailScreen.kt",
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
    fun `functional rows and action menus require leading visuals`() {
        val settings = settingsSource()
        assertFalse("设置首页功能行复用 BiliOptionRow 或 BiliNavigationRow", "BiliGroupItem(" in settings)
        val group = source("components/BiliGroup.kt")
        assertTrue(group.substringAfter("fun BiliOptionRow(").substringBefore(") {").contains("icon: ImageVector,"))
        assertTrue(group.substringAfter("fun BiliNavigationRow(").substringBefore(") {").contains("leading: @Composable RowScope.() -> Unit,"))
        val menuOwners = allKotlin().filter { "DropdownMenuItem(" in it.readText() }
            .map { it.relativeTo(uiRoot).path }
        // 连体按钮溢出项是原有标签的替代展示。
        assertTrue("操作菜单必须使用 BiliActionMenuItem：$menuOwners", menuOwners.all {
            it == "components/BiliActionMenuItem.kt" || it == "components/BiliChoiceButtons.kt"
        })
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
    fun `live spectrum stays alive across all player pages`() {
        val screen = source("player/NowPlayingScreen.kt")
        val body = screen.substringAfter("private fun NowPlayingBody(")
            .substringBefore("private fun NowPlayingHeading(")
        assertTrue(
            "实时频谱必须在分页之外订阅，封面页回收时不能取消",
            body.substringBefore("HorizontalPager(").contains("rememberSeekLevels(state, footerReveal > 0f)"),
        )
        assertTrue("封面页应复用提升后的实时频谱状态", body.contains("levels = levels"))
        val media = screen.substringAfter("private fun NowPlayingMedia(")
            .substringBefore("private fun NowPlayingSeekArea(")
        assertFalse("分页内不能重新订阅实时频谱", media.contains("rememberSeekLevels("))
        val seekArea = screen.substringAfter("private fun NowPlayingSeekArea(")
        assertFalse("进度区不能重新订阅实时频谱", seekArea.contains("rememberSeekLevels("))
    }

    @Test
    fun `peer views use underline tabs and local choices use connected buttons`() {
        assertTrue(source("components/BiliContentTabs.kt").contains("PrimaryTabRow("))
        assertTrue(source("components/BiliChoiceButtons.kt").contains("ButtonGroupDefaults.connectedMiddleButtonShapes"))
        for (path in listOf("library/LibraryScreen.kt", "imports/ImportScreen.kt", "stats/StatsScreen.kt")) {
            val page = source(path)
            assertTrue("$path 平级视图使用下划线标签", page.contains("BiliContentTabs("))
            assertFalse("$path 顶部不使用连体按钮", page.contains("BiliChoiceButtons("))
        }
        for (path in listOf("home/HomeScreen.kt", "settings/LoudnessLibrary.kt",
            "settings/LoudnessScreen.kt", "settings/SettingsPreferenceCards.kt", "components/ImportUi.kt")) {
            assertTrue("$path 局部单选使用连体按钮", source(path).contains("BiliChoiceButtons("))
        }
        val library = source("settings/LoudnessLibrary.kt")
        assertTrue("响度筛选切换时重播结果列表入场", library.contains("remember(filter) { EntranceTracker() }") &&
            library.contains("rememberListEntranceModifier("))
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
        val numberSlot = row.substringAfter("Box(Modifier.width(width), contentAlignment = Alignment.Center)")
            .substringBefore("if (leading != null)")
        assertTrue("播放动条与编号共用居中列，有封面时保留排名",
            numberSlot.contains("if (isCurrent && leading == null) PlayingIndicator(isPlaying)") &&
                numberSlot.contains("text = number"))
        val indicator = row.substringAfter("fun PlayingIndicator(").substringBefore("/**")
        assertTrue("播放指示统一使用主题色", indicator.contains("val color = MaterialTheme.colorScheme.primary"))
        assertTrue("三柱在封面中央对齐", row.contains("Box(contentAlignment = Alignment.Center)") &&
            indicator.contains("Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally)") &&
            indicator.contains("verticalAlignment = Alignment.CenterVertically"))
    }

    @Test
    fun `player queue is a peer page and selection does not navigate`() {
        val screen = source("player/NowPlayingScreen.kt")
        val layer = source("layers/PlayerSurfaceLayer.kt")
        assertTrue("启动进入中间页，收起后保留最后一页",
            layer.substringBefore("if (!visible) return").contains("rememberSaveable { mutableStateOf(PlayerPage.Cover) }") &&
                layer.contains("initialPage = playerPage") && layer.contains("onPageChanged = { playerPage = it }"))
        assertTrue("队列按钮滑到左页", screen.contains("goToPage(PlayerPage.Queue)"))
        assertTrue("按钮和手势使用相同的吸附动画", screen.contains("animationSpec = BiliMotion.PlayerPageSnap") &&
            screen.contains("snapAnimationSpec = BiliMotion.PlayerPageSnap"))
        val page = source("player/QueuePage.kt")
        assertTrue("队列移除复用危险操作确认框", page.contains("BiliDestructiveConfirmation("))
        assertFalse("队列封面不显示曲内进度", page.contains("LinearProgressIndicator("))
        assertTrue("专辑队列隐藏重复标题", page.contains("if (!current.isAlbum)"))
        assertTrue("选歌只切换曲目", page.contains("controller.jumpToQueueIndex(index)") && page.contains("live.queueKey == current.key"))
        assertTrue("选歌按队列条目身份校验", page.contains("live.queue.getOrNull(index)?.itemId == entry.itemId"))
        assertTrue("封面按会话身份切换", page.contains("controller.switchSession(item.key)") &&
            page.contains("QueueCover(item.covers"))
        assertTrue("标题行集成共享队列工具与编辑入口", page.contains("QueueTools(controller, state, current)") &&
            page.contains("编辑队列"))
        assertTrue("队列组合封面可复用且支持一至四张", page.contains("internal fun QueueCover(") &&
            page.contains("covers.take(4)"))
        val panel = source("player/PlaylistPanel.kt")
        assertTrue("队列列表按条目身份使用稳定 key", panel.contains("block.entries[it].itemId"))
        assertTrue("单组队列默认平铺、混合组可折叠", panel.contains("blocks.size > 1") && panel.contains("expanded"))
        val edit = source("player/EditableTracks.kt")
        assertTrue("只允许顶层长按拖动和整组移除", edit.contains("awaitLongPressOrCancellation") &&
            edit.contains("moveBlock(") && edit.contains("removeBlock("))
        assertFalse("组内曲目只读", edit.contains("moveInGroup") || edit.contains("detachTrack"))
        assertTrue("编辑和浏览复用专辑头，编辑默认收拢", edit.contains("AlbumHeader(") &&
            edit.contains("expanded[block.key] == true"))
        assertFalse("切换队列和歌曲均停留在左页", page.contains("goToPage("))
        assertFalse("播放器分页不拦截返回", screen.contains("BackHandler("))
        assertTrue("三页共用外层收起逻辑", layer.contains("BackHandler(enabled = !compact) { onClose() }"))
        assertFalse("队列不再使用抽屉", screen.contains("ModalBottomSheet("))
    }
}
