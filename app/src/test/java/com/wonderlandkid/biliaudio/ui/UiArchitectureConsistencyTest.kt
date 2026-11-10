package com.wonderlandkid.biliaudio.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * UI 架构一致性守卫（v0.24.0）。
 *
 * 这些测试不是测像素，而是防止未来页面重新出现“同类组件各写一套”的回归：
 * - 详情页必须使用 BiliDetailScaffold；
 * - 禁止空点击；
 * - 发现页区块必须走 BiliSection/BiliAlbumRow；
 * - 设置卡片首行必须走 BiliGroupHeader；
 * - 新页面底部迷你条留白必须走 BiliLayout token。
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
            "login/LoginScreen.kt",
            "settings/DiagnosticsScreen.kt",
            "settings/CacheManagementScreen.kt",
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
    fun `home uses editorial design language`() {
        val home = source("home/HomeScreen.kt")
        assertTrue("发现页页头必须使用 BiliPageHeader", home.contains("BiliPageHeader("))
        assertTrue("发现页区块必须使用 EditorialSectionHeader", home.contains("EditorialSectionHeader("))
        assertTrue(
            "发现页封面必须使用 AlbumArtwork/AlbumCard（封面直接作为内容，不套卡片）",
            home.contains("AlbumArtwork(") || home.contains("AlbumCard("),
        )
        assertFalse("发现页不能再使用统一卡片分区", home.contains("BiliSection("))
        assertFalse("发现页不能再私有实现 HomeSectionCard", home.contains("private fun HomeSectionCard"))
    }

    @Test
    fun `custom design system is not material default`() {
        val theme = File(uiRoot, "theme/Theme.kt").readText()
        assertFalse("主题不能再用 Dynamic Color 决定全局色板", theme.contains("rememberDynamicColorScheme"))
        assertTrue("主题必须提供 LocalBiliExtras 扩展 token", theme.contains("LocalBiliExtras"))
        val bottomNav = source("components/BottomNav.kt")
        assertFalse("底部导航不能再用 M3 NavigationBar", bottomNav.contains("NavigationBar("))
        val nowPlaying = source("player/NowPlayingScreen.kt")
        assertFalse("正在播放页不能再用 M3 Slider 作为进度条", nowPlaying.contains("Slider("))
        assertTrue("正在播放页使用自定义 BiliScrubber", nowPlaying.contains("BiliScrubber("))
    }

    @Test
    fun `settings cards use shared header`() {
        val settings = source("settings/SettingsScreen.kt")
        assertTrue("设置卡片首行必须使用 BiliGroupHeader", settings.contains("BiliGroupHeader("))
        assertFalse("设置页不能再私有实现 SettingsHeaderRow", settings.contains("private fun SettingsHeaderRow"))
    }

    @Test
    fun `new pages use mini player bottom token`() {
        val pages = listOf(
            "home/RecentAlbumsScreen.kt",
            "playlist/PlaylistDetailScreen.kt",
            "stats/StatsScreen.kt",
        )
        pages.forEach { page ->
            val text = source(page)
            assertFalse("$page 不应硬编码 96.dp 底部留白", text.contains("bottom = 96.dp"))
            assertTrue("$page 应使用 BiliLayout.contentBottomWithMiniPlayer", text.contains("contentBottomWithMiniPlayer"))
        }
    }
}
