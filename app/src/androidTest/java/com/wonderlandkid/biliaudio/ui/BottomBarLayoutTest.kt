package com.wonderlandkid.biliaudio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.components.BiliBottomBar
import com.wonderlandkid.biliaudio.ui.components.MainTab
import com.wonderlandkid.biliaudio.ui.components.bottomBarIconTag
import com.wonderlandkid.biliaudio.ui.components.bottomBarItemTag
import com.wonderlandkid.biliaudio.ui.components.bottomBarLabelTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BottomBarLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bottomBarTabsHaveEqualWidthHeightAndCenterAlignedContent() {
        compose.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    BiliBottomBar(
                        current = MainTab.HOME,
                        onSelect = {},
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    )
                }
            }
        }
        compose.waitForIdle()

        assertLayoutGeometry()
        compose.onNodeWithTag(bottomBarItemTag(MainTab.HOME)).assertIsSelected()
    }

    @Test
    fun bottomBarGeometryStaysStableAcrossSelection() {
        val selected = mutableStateOf(MainTab.HOME)
        compose.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    BiliBottomBar(
                        current = selected.value,
                        onSelect = { selected.value = it },
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    )
                }
            }
        }

        MainTab.entries.forEach { tab ->
            compose.onNodeWithTag(bottomBarItemTag(tab)).performClick()
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(tab, selected.value) }
            compose.onNodeWithTag(bottomBarItemTag(tab)).assertIsSelected()
            assertLayoutGeometry()
        }
    }

    private fun assertLayoutGeometry() {
        val itemBounds = MainTab.entries.associateWith { bounds(bottomBarItemTag(it)) }
        val home = itemBounds.getValue(MainTab.HOME)
        assertTrue("底栏触控高度至少 48dp", home.heightDpValue >= 48f)

        MainTab.entries.drop(1).forEach { tab ->
            val item = itemBounds.getValue(tab)
            assertEquals("${tab.label} 与发现等宽", home.widthDpValue, item.widthDpValue, 0.5f)
            assertEquals("${tab.label} 与发现等高", home.heightDpValue, item.heightDpValue, 0.5f)
            assertEquals("${tab.label} 与发现顶边对齐", home.top.value, item.top.value, 0.5f)
            assertEquals("${tab.label} 与发现底边对齐", home.bottom.value, item.bottom.value, 0.5f)
        }

        val ordered = MainTab.entries.map { itemBounds.getValue(it) }
        val gaps = ordered.zipWithNext { left, right -> right.left.value - left.right.value }
        assertEquals("三个 Tab 水平分布间距一致", gaps[0], gaps[1], 0.5f)
        assertTrue(
            "三个 Tab 从左到右依次排列",
            ordered[0].right.value <= ordered[1].left.value &&
                ordered[1].right.value <= ordered[2].left.value,
        )

        var iconTop: Float? = null
        var labelTop: Float? = null
        MainTab.entries.forEach { tab ->
            val item = itemBounds.getValue(tab)
            val icon = bounds(bottomBarIconTag(tab))
            val label = bounds(bottomBarLabelTag(tab))
            val itemCenterX = (item.left.value + item.right.value) / 2f
            val iconCenterX = (icon.left.value + icon.right.value) / 2f
            val labelCenterX = (label.left.value + label.right.value) / 2f
            assertEquals("${tab.label} 图标与条目的水平中心对齐", itemCenterX, iconCenterX, 0.5f)
            assertEquals("${tab.label} 文字与条目的水平中心对齐", itemCenterX, labelCenterX, 0.5f)
            assertEquals("${tab.label} 图标与文字水平中心对齐", iconCenterX, labelCenterX, 0.5f)
            if (iconTop == null) {
                iconTop = icon.top.value
                labelTop = label.top.value
            } else {
                assertEquals("${tab.label} 图标高度位置一致", iconTop!!, icon.top.value, 0.5f)
                assertEquals("${tab.label} 文字高度位置一致", labelTop!!, label.top.value, 0.5f)
            }
        }
    }

    private fun bounds(tag: String): DpRect =
        compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private val DpRect.widthDpValue: Float get() = right.value - left.value
    private val DpRect.heightDpValue: Float get() = bottom.value - top.value
}
