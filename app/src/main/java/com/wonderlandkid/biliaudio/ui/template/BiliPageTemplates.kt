package com.wonderlandkid.biliaudio.ui.template

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.components.TactileIconButton
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 层级页面模板（v0.29.0 编辑式重设计）。
 *
 * - 顶栏不再使用 M3 `TopAppBar`（默认高度/排版会带来「Material 示例」感），
 *   改为透明浮层：左侧触感圆形返回键 + 可选小标题 + actions；
 * - 页面背景透明，允许页面自己铺 [com.wonderlandkid.biliaudio.ui.components.AmbientBackdrop]；
 * - 系统栏 inset 由外层 AppNavHost 的 Scaffold 统一处理。
 */
@Composable
fun BiliTopBar(
    onBack: () -> Unit,
    title: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TactileIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            onClick = onBack,
            size = 40.dp,
            iconSize = 20.dp,
        )
        if (!title.isNullOrBlank()) {
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = extras.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        actions()
    }
}

/**
 * 层级页面统一 Scaffold：透明背景 + 编辑式顶栏 + Snackbar + 内容。
 *
 * 使用方式：
 * ```
 * BiliDetailScaffold(title = "编辑分割点", onBack = onBack, snackbarHostState = snackbar) { inner ->
 *     Column(Modifier.padding(inner)) { ... }
 * }
 * ```
 */
@Composable
fun BiliDetailScaffold(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    snackbarHostState: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            snackbarHostState?.let {
                SnackbarHost(
                    hostState = it,
                    modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal),
                )
            }
        },
        topBar = {
            // 顶部浮层加一层非常轻的渐变 scrim：页面内容滚到顶栏下方时仍保持文字/图标可读。
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0f),
                        ),
                    ),
                ),
            ) {
                BiliTopBar(
                    onBack = onBack,
                    title = title,
                    actions = actions,
                )
            }
        },
    ) { innerPadding ->
        content(innerPadding)
    }
}

/** 层级页面顶栏内容区统一顶部间距（需要展示页内大标题时使用）。 */
val DetailContentTopPadding = Spacing.sm
