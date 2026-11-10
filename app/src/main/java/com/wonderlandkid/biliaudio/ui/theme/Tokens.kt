package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 哔哩专辑设计系统 token（v0.29.0 重做）。
 *
 * 视觉语言：Editorial（编辑式排版）+ Spatial（空间/景深）+ Modern Skeuomorphism（现代轻拟物）。
 * - 排版：标题用衬线（Editorial 的「出版物」气质），正文/控件用无衬线（可读性）；
 * - 形状：比 Material 3 默认更克制的小圆角（内容优先，而不是卡片优先）；
 * - 间距：页面左右留白更宽（24dp），区块之间留出呼吸感；
 * - 空间：封面有真实投影与细高光边，控件有轻微明暗层次。
 */

private val Serif = FontFamily.Serif
private val Sans = FontFamily.SansSerif

/**
 * 自定义 Typography。
 *
 * - display / headline 使用衬线字体（中文由系统 Noto Serif CJK 渲染），形成编辑式气质；
 * - title / body / label 使用无衬线，保证控件与正文的清晰度；
 * - label 系列收紧字重并加大字距，用作 overline / 元信息。
 */
val BiliTypography = androidx.compose.material3.Typography(
    displayLarge = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 52.sp,
        lineHeight = 56.sp,
        letterSpacing = (-1.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-1.2).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.2.sp,
    ),
)

/**
 * 设计系统扩展字形：不属于 M3 语义角色、但在「编辑式排版」里高频使用的样式。
 */
object BiliType {
    /** 区块 overline：全大写 + 大字距的小号文字（如「RECENTLY PLAYED」）。 */
    val overline = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.9.sp,
    )

    /** 页面主标题（编辑式大标题，衬线）。 */
    val masthead = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-1.2).sp,
    )

    /** 区块标题（衬线，比 masthead 小一号）。 */
    val sectionTitle = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    )

    /** 等宽数字（进度时间、曲目序号），避免数字跳动。 */
    val timecode = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    )

    /** 曲目序号（01 / 02…，细字重 + 字距）。 */
    val trackIndex = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum",
    )
}

/** 形状 token：比 M3 默认更克制，内容（封面/列表）优先于容器。 */
val BiliShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(3.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(5.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
)

object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
    val huge = 64.dp
}

object Dimens {
    val screenPadding = 24.dp
    val cardCorner = 12.dp
    val coverCorner = 6.dp
    val bottomBarHeight = 64.dp
    val miniPlayerHeight = 64.dp
}

/** 空间/投影 token：只有「实体」（封面、主控件、悬浮条）才允许有投影。 */
object BiliElevation {
    /** 专辑封面：真实的纸/板质感投影。 */
    val artwork = 26.dp
    /** 大封面 hero（专辑详情）更深的落影。 */
    val artworkHero = 34.dp
    /** 悬浮控件 / 迷你播放条。 */
    val floating = 16.dp
    /** 小型触感控件（圆形按钮）。 */
    val control = 6.dp
}

/** 页面/组件统一布局 token。 */
object BiliLayout {
    val pageHorizontal = 24.dp
    val pageBottom = 40.dp
    val sectionGap = 40.dp
    val sectionHeaderVertical = 20.dp
    val groupItemHorizontal = 16.dp
    val groupItemVertical = 14.dp
    val leadingIconSize = 20.dp
    val listCoverSize = 44.dp
    val listCoverCorner = 4.dp
    val contentBottomWithMiniPlayer = 104.dp
    /** 迷你条实际占用的内容高度（悬浮层，不含底部导航/系统栏）。 */
    val miniPlayerContentInset = 76.dp

    /** 编辑式封面墙：封面宽度。 */
    val shelfArtwork = 148.dp
    /** 编辑式网格：双列封面宽度由外部按可用宽度平分。 */
    val gridGap = 20.dp
    /** Hero 大封面占可用的宽度比例（专辑详情）。 */
    const val heroArtworkFraction = 0.62f
}
