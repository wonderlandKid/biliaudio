package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** 主导航三个 Tab。 */
enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("发现", Icons.Rounded.Explore),
    LIBRARY("音乐库", Icons.Rounded.LibraryMusic),
    SETTINGS("设置", Icons.Rounded.Settings),
}

internal fun bottomBarItemTag(tab: MainTab) = "bottom_bar_item_${tab.name}"
internal fun bottomBarIconTag(tab: MainTab) = "bottom_bar_icon_${tab.name}"
internal fun bottomBarLabelTag(tab: MainTab) = "bottom_bar_label_${tab.name}"

@Composable
fun BiliBottomBar(
    current: MainTab,
    onSelect: (MainTab) -> Unit,
    windowInsets: WindowInsets = NavigationBarDefaults.windowInsets,
) {
    NavigationBar(
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        windowInsets = windowInsets,
    ) {
        MainTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = current == tab,
                onClick = { onSelect(tab) },
                modifier = Modifier.testTag(bottomBarItemTag(tab)),
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        modifier = Modifier.testTag(bottomBarIconTag(tab)),
                    )
                },
                label = { Text(tab.label, modifier = Modifier.testTag(bottomBarLabelTag(tab))) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                    indicatorColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}
