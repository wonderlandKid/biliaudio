package com.wonderlandkid.biliaudio.ui

import android.app.Activity
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wonderlandkid.biliaudio.BiliAudioApp
import com.wonderlandkid.biliaudio.di.AppContainer
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.BiliPink
import com.wonderlandkid.biliaudio.ui.theme.rememberBiliPressIndication
import com.wonderlandkid.biliaudio.ui.theme.LocalCoverAppearance
import com.wonderlandkid.biliaudio.ui.theme.rememberCoverAppearance
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 从任意 Composable 获取应用级依赖容器。 */
@Composable
fun rememberAppContainer(): AppContainer {
    val context = LocalContext.current
    return (context.applicationContext as BiliAudioApp).container
}

/**
 * 统一的 ViewModel 创建方式：直接注入 [AppContainer]。
 *
 * 用法：
 * ```
 * val vm: HomeViewModel = appViewModel { c -> HomeViewModel(c.albumRepository) }
 * ```
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    crossinline create: (AppContainer) -> VM,
): VM {
    val context = LocalContext.current
    return viewModel(
        factory = viewModelFactory {
            initializer { create((context.applicationContext as BiliAudioApp).container) }
        },
    )
}

/** 跟随设置的应用主题壳。 */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val container = rememberAppContainer()
    val settings by container.settingsRepository.settings.collectAsState()
    val dark = settings.darkTheme ?: isSystemInDarkTheme()
    // 全局主题种子跟随当前播放封面：只订阅「封面变化」，不会随 250ms 进度 tick 重组整个 App。
    val coverState by produceState<Pair<Boolean, Any?>>(initialValue = false to null) {
        container.playbackController.state
            .map { state -> (state.currentTrack != null) to state.queue.getOrNull(state.currentIndex)?.coverModel() }
            .distinctUntilChanged()
            .collect { cover -> value = cover }
    }
    // v0.71.0：色板过渡交给 BiliAudioTheme（两个色板逐 role 插值）。
    // 直接动画种子色会让 materialkolor 每帧重算整套色板，中途经过刺眼颜色并闪烁。
    val coverAppearance = rememberCoverAppearance(coverState.second, coverState.first, BiliPink)

    com.wonderlandkid.biliaudio.ui.theme.BiliAudioTheme(darkTheme = dark, seedColor = coverAppearance.seed) {
        // Material 3 控件使用各自的 ripple，LocalIndication 只接管普通 clickable 等控件。
        CompositionLocalProvider(
            LocalIndication provides rememberBiliPressIndication(),
            LocalCoverAppearance provides coverAppearance,
            content = content,
        )
    }
}
