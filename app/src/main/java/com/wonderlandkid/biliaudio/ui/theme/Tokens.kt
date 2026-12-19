package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Material 3 Expressive 形状尺度（v0.64.0）。
 *
 * 采用 M3E 规范值（4/8/12/16/28）而不是旧版 8/12/16/22/28：
 * 小元件更利落，大容器更圆润，形成"块面感"。页面里请用 `MaterialTheme.shapes` 引用，
 * 不要写裸 dp；新增大容器用 [Dimens.cardCorner] / [Dimens.heroCorner]。
 */
val BiliShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Material 3 Expressive 字体层级（v0.64.0）。
 *
 * 比旧版更大更重：大标题 36→40、页内标题 26→30、区块标题 22→24，
 * 拉开"标题很重、正文很轻"的对比。中文不使用负 letter-spacing（会挤字）。
 */
val BiliTypography = Typography().let { base ->
    base.copy(
        displayLarge = TextStyle(
            fontWeight = FontWeight.Black,
            fontSize = 52.sp,
            lineHeight = 58.sp,
            letterSpacing = (-1).sp,
        ),
        displayMedium = TextStyle(
            fontWeight = FontWeight.Black,
            fontSize = 40.sp,
            lineHeight = 46.sp,
            letterSpacing = (-0.5).sp,
        ),
        headlineLarge = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 34.sp,
            lineHeight = 40.sp,
        ),
        headlineMedium = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            lineHeight = 36.sp,
        ),
        titleLarge = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
        ),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

object Dimens {
    /** 卡片圆角（M3E extraLarge 28dp，v0.64.0 由 22dp 上移）。 */
    val cardCorner = 28.dp
    /** Hero 大图（专辑封面 / 播放页封面）圆角。 */
    val heroCorner = 32.dp
}

/**
 * 页面/组件统一布局 token（v0.24.0）。
 *
 * 页面里禁止再按心情写 padding 数字；横向页面留白统一 [pageHorizontal]，
 * 列表封面/图标尺寸 [listCoverSize]/[leadingIconSize]。
 */
object BiliLayout {
    val pageHorizontal = Spacing.lg
    val pageBottom = Spacing.xxl
    val sectionHeaderVertical = Spacing.md
    /** 卡片内条目/胶囊按钮的左右留白（v0.69.0：12→16，避免按钮贴卡片边界）。 */
    val groupItemHorizontal = Spacing.lg
    val groupItemVertical = Spacing.sm + 2.dp
    val leadingIconSize = 22.dp
    val navigationRowMinHeight = 72.dp
    val navigationArrowSize = 18.dp
    val listCoverSize = 48.dp
    /** 列表封面圆角（v0.64.0：12 → 14，和 M3E 形状尺度对齐）。 */
    val listCoverCorner = 14.dp
    /** 迷你条实际占用的内容高度（悬浮层，不含底部导航/系统栏）。 */
    val miniPlayerContentInset = 72.dp
    /** 标准列表内容留白：左右页面边距、顶部 8dp、底部常规间距。 */
    val listContentPadding = PaddingValues(
        start = pageHorizontal,
        end = pageHorizontal,
        top = Spacing.sm,
        bottom = pageBottom,
    )
}
