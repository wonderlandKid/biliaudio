package com.wonderlandkid.biliaudio.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion

/** 一级 Tab 路由集合：平级瞬切与滚动位置恢复共用同一份定义。 */
internal val RootTabRoutes = setOf(Routes.HOME, Routes.LIBRARY, Routes.SETTINGS)

// 层级页面进出都移动整屏宽度，方向相反，共用缓动曲线。
private val PageSlideSpec = tween<IntOffset>(
    durationMillis = BiliMotion.PageTransitionMs,
    easing = BiliMotion.Emphasized,
)

internal fun slideInFromRight(): EnterTransition =
    slideInHorizontally(animationSpec = PageSlideSpec) { it }

internal fun slideInFromLeft(): EnterTransition =
    slideInHorizontally(animationSpec = PageSlideSpec) { -it }

internal fun slideOutToLeft(): ExitTransition =
    slideOutHorizontally(animationSpec = PageSlideSpec) { -it }

internal fun slideOutToRight(): ExitTransition =
    slideOutHorizontally(animationSpec = PageSlideSpec) { it }

// 一级 Tab 的转场只在「Tab ↔ 详情页」时生效：
// - 从 Tab 进入详情：Tab 整页向左退出（新页从右进入）；
// - 从详情返回 Tab：Tab 从左侧整页回位（详情向右退出）；
// - Tab 之间切换：仍然瞬时（平级，不做方向动画）。
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnterTransition(): EnterTransition =
    if (initialState.destination.route in RootTabRoutes) EnterTransition.None else slideInFromLeft()

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExitTransition(): ExitTransition =
    if (targetState.destination.route in RootTabRoutes) ExitTransition.None else slideOutToLeft()

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.tabPopEnterTransition(): EnterTransition =
    if (initialState.destination.route in RootTabRoutes) EnterTransition.None else slideInFromLeft()
