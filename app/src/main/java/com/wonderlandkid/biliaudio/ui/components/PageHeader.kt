package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliType
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 三个主页面（发现 / 音乐库 / 设置）的编辑式页头（v0.29.0 重设计）。
 *
 * 结构（自上而下）：
 * - overline：小号、大字距的全大写标签（可选）；
 * - 衬线大标题：编辑式视觉重心；
 * - 副标题：统计/说明，低对比度；
 * - 右侧 actions（可选）。
 *
 * 与旧版区别：不再使用 M3 displayMedium 的无衬线大标题 + 紧贴内容；
 * 现在通过更多留白与衬线字体建立「出版物封面」的气质。
 *
 * @param title 大标题
 * @param subtitle 统计/说明行，可空
 * @param overline 顶部小标签，可空
 * @param actions 标题右侧操作（可选）
 */
@Composable
fun BiliPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    overline: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val extras = LocalBiliExtras.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = BiliLayout.pageHorizontal,
                end = BiliLayout.pageHorizontal,
                top = Spacing.xl,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                if (!overline.isNullOrBlank()) {
                    Overline(text = overline)
                    Spacer(Modifier.height(Spacing.sm))
                }
                Text(
                    text = title,
                    style = BiliType.masthead,
                    color = extras.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = extras.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
}

/** Tab 页内容容器统一顶部留白（与 [BiliPageHeader] 搭配）。 */
val PageContentTopPadding = Spacing.sm
