package com.wonderlandkid.biliaudio.ui.album

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.wonderlandkid.biliaudio.MainActivity
import com.wonderlandkid.biliaudio.R
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job

/** 任务仍由专辑页管理，锁屏期间用一个前台服务覆盖所有排队的缓存操作。 */
internal class CacheService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val channel = "audio_cache"
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "音频缓存", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        try {
            startForeground(4103, NotificationCompat.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_stat_biliaudio)
                .setContentTitle("正在缓存专辑音频")
                .setContentText("可锁屏，返回专辑页查看进度或取消")
                .setContentIntent(open).setOngoing(true).setProgress(0, 0, true).build())
            lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BiliAudio:Cache")
                .apply { acquire(6 * 60 * 60_000L) }
        } catch (e: RuntimeException) {
            Diag.log("Cache", "foreground unavailable ${e.javaClass.simpleName}")
            stopSelf()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Diag.log("Cache", "foreground timeout")
        tasks.toList().forEach { it.cancel() }
        stopSelf()
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private val tasks = mutableSetOf<Job>()

        @androidx.annotation.MainThread
        suspend fun <T> during(context: Context, block: suspend () -> T): T {
            val job = currentCoroutineContext().job
            tasks.add(job)
            val intent = Intent(context, CacheService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
                return block()
            } finally {
                tasks.remove(job)
                if (tasks.isEmpty()) context.stopService(intent)
            }
        }
    }
}
