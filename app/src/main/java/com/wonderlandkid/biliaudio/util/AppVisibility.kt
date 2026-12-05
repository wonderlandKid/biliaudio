package com.wonderlandkid.biliaudio.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 进程级「App 是否在前台」：按 Activity START/STOP 计数。
 *
 * 完全遮挡本应用的外部 Activity（文件选择器、系统授权页等）计为后台；
 * 供桌面歌词服务在后台才显示窗口，避免依赖某个页面的生命周期。
 */
class AppVisibility : Application.ActivityLifecycleCallbacks {

    private val startedActivities = AtomicInteger(0)
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    override fun onActivityStarted(activity: Activity) {
        if (startedActivities.incrementAndGet() == 1) {
            setForeground(true)
        }
    }

    override fun onActivityStopped(activity: Activity) {
        if (startedActivities.decrementAndGet() <= 0) {
            startedActivities.set(0)
            setForeground(false)
        }
    }

    private fun setForeground(foreground: Boolean) {
        if (_isForeground.value == foreground) return
        _isForeground.value = foreground
        Diag.log("App", "visibility foreground=$foreground")
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
