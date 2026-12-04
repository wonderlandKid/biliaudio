package com.wonderlandkid.biliaudio.ui.imports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.util.Diag

private val biliAppPackages = listOf("tv.danmaku.bili", "com.bilibili.app.in")

internal fun openBiliVideo(context: Context, video: BiliVideoInfo): Boolean {
    val webUri = Uri.parse("https://www.bilibili.com/video").buildUpon().appendPath(video.bvid).build()
    val appUri = video.aid.takeIf { it > 0 }?.let { Uri.parse("bilibili://video/$it") }
    for (appPackage in biliAppPackages) {
        // 指定客户端包名，避免系统把 HTTPS 链接先交给浏览器。
        val openedNative = appUri != null && context.tryOpenVideo(appUri, appPackage)
        if (openedNative || context.tryOpenVideo(webUri, appPackage)) {
            Diag.log("Import", "opened video app=$appPackage")
            return true
        }
    }
    val opened = context.tryOpenVideo(webUri)
    Diag.log("Import", if (opened) "opened video web fallback" else "no video link handler")
    return opened
}

private fun Context.tryOpenVideo(uri: Uri, appPackage: String? = null): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(appPackage)
    return try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
