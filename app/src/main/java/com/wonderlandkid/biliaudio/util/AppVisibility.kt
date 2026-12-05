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
 * 配置变更（旋转/重建）造成的旧 Activity STOP 不算退后台。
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
        val remaining = startedActivities.decrementAndGet()
        if (remaining > 0) return
        startedActivities.set(0)
        // 配置变更导致的 STOP 不是退到后台：旧 Activity 销毁后新 Activity 会紧接着 START。
        if (!shouldReportBackground(remaining, activity.isChangingConfigurations)) return
        setForeground(false)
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

/** STOP 后是否应对外宣布进入后台；配置变更造成的 STOP 保持前台。 */
internal fun shouldReportBackground(remainingStarted: Int, changingConfigurations: Boolean): Boolean =
    remainingStarted <= 0 && !changingConfigurations
