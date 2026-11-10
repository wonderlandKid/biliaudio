package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 主导航三个 Tab。 */
enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("发现", Icons.Rounded.Explore),
    LIBRARY("音乐库", Icons.Rounded.LibraryMusic),
    SETTINGS("设置", Icons.Rounded.Settings),
}

/**
 * 自定义底部导航（v0.29.0 编辑式重设计，不再使用 M3 `NavigationBar`）。
 *
 * 视觉：
 * - 扁平页面底色（`colorScheme.background`），没有毛玻璃/没有 elevation 阴影；
 * - 顶部 1px hairline 分隔（书页式的「页脚线」），不是 Material 的 tonal 水面；
 * - 每个 Tab：22dp 图标 + 10sp 标签；选中用强调色 + 下方 2dp 指示短线，未选中用三级文字色；
 * - 指示线宽度/透明度、图标颜色/缩放都走 [BiliMotion] 曲线。
 *
 * 布局/行为：
 * - 高度自适应：内容高度 + [WindowInsets.navigationBars]（AppNavHost 会通过 `onSizeChanged`
 *   读取实际高度来抬升迷你播放条，这里必须自己处理 inset，不能依赖 M3 组件）；
 * - [MainTab] 枚举与 `BiliBottomBar(current, onSelect)` 签名保持不变。
 */
@Composable
fun BiliBottomBar(
    current: MainTab,
    onSelect: (MainTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { tab ->
                BottomNavItem(
                    tab = tab,
                    selected = current == tab,
                    onClick = { onSelect(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 单个 Tab：图标 + 标签 + 选中指示线；用 selectable 提供正确的无障碍语义（Role.Tab）。 */
@Composable
private fun BottomNavItem(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = LocalBiliExtras.current
    val interactionSource = remember { MutableInteractionSource() }
    val tint by animateColorAsState(
        targetValue = if (selected) extras.accent else extras.textTertiary,
        animationSpec = tween(
            durationMillis = BiliMotion.Short4,
            easing = BiliMotion.Standard,
        ),
        label = "bottomNavTint",
    )
    val indicatorWidth by animateDpAsState(
        targetValue = if (selected) 18.dp else 5.dp,
        animationSpec = BiliMotion.settleSpring(),
        label = "bottomNavIndicatorWidth",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(
            durationMillis = BiliMotion.Short4,
            easing = BiliMotion.Standard,
        ),
        label = "bottomNavIndicatorAlpha",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.94f,
        animationSpec = BiliMotion.settleSpring(),
        label = "bottomNavIconScale",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
            color = tint,
            maxLines = 1,
        )
        Spacer(Modifier.height(Spacing.xs))
        Box(
            modifier = Modifier
                .width(indicatorWidth)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(extras.accent.copy(alpha = indicatorAlpha)),
        )
    }
}
