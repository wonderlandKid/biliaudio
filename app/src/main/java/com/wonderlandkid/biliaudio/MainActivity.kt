package com.wonderlandkid.biliaudio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.wonderlandkid.biliaudio.ui.AppTheme
import com.wonderlandkid.biliaudio.ui.navigation.AppNavHost
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_DESKTOP_LYRICS_SETTINGS = "open_desktop_lyrics_settings"

        private val _openDesktopLyricsSettings = MutableStateFlow(0)

        /** 媒体卡片未授权时跳转设置页的请求计数；AppNavHost 监听它切换到设置 Tab。 */
        val openDesktopLyricsSettings: StateFlow<Int> = _openDesktopLyricsSettings
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                NotificationPermissionRequest()
                AppNavHost()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_DESKTOP_LYRICS_SETTINGS, false) != true) return
        intent.removeExtra(EXTRA_OPEN_DESKTOP_LYRICS_SETTINGS)
        _openDesktopLyricsSettings.update { it + 1 }
    }

    // 维测：App 前后台切换（排查“回前台后状态不对/转场异常/音频焦点问题”）。
    override fun onStart() {
        super.onStart()
        Diag.log("App", "UI foreground")
    }

    override fun onStop() {
        Diag.log("App", "UI background")
        super.onStop()
    }
}

/** Android 13+ 通知栏播放控制需要 POST_NOTIFICATIONS 权限。 */
@androidx.compose.runtime.Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // 维测：拒绝后通知栏/锁屏不会有播放控制（排查“通知栏没有控制”时先看这条）。
        Diag.log("App", "notification permission granted=$granted")
    }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
