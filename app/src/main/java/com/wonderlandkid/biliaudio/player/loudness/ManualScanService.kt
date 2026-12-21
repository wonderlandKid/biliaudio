package com.wonderlandkid.biliaudio.player.loudness

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.wonderlandkid.biliaudio.BiliAudioApp
import com.wonderlandkid.biliaudio.MainActivity
import com.wonderlandkid.biliaudio.R
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** 只在用户手动补扫期间保活。扫描和已完成记录仍由 Normalization 管理。 */
internal class ManualScanService : Service() {
    private val manager by lazy { (application as BiliAudioApp).container.normalization }
    private val scope = MainScope()
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        watcher?.cancel()
        try {
            showNotification()
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BiliAudio:ManualScan")
                .apply { setReferenceCounted(false) }.also { wakeLock = it }
            lock.acquire(LOCK_MS)
            manager.beginPreparedScan()
            Diag.log("Play", "loudness manual service started")
            watcher = scope.launch {
                // 长任务按需续期，异常失联时让唤醒锁自行过期。
                while (withTimeoutOrNull(LOCK_MS / 2) {
                    manager.manualScan.first { it == ManualScan.Idle || it == ManualScan.Finished }
                } == null) lock.acquire(LOCK_MS)
                stopSelf(startId)
            }
        } catch (e: RuntimeException) {
            manager.scanUnavailable(e)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun showNotification() {
        val channel = "loudness_scan"
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "响度分析", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        startForeground(4102, NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_biliaudio)
            .setContentTitle("正在分析响度")
            .setContentText("可锁屏，返回应用查看进度或取消")
            .setContentIntent(open)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build())
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Diag.log("Play", "loudness manual service timeout")
        manager.closeManualScan()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        Diag.log("Play", "loudness manual service stopped")
        super.onDestroy()
    }

    private companion object {
        const val LOCK_MS = 10 * 60_000L
    }
}
