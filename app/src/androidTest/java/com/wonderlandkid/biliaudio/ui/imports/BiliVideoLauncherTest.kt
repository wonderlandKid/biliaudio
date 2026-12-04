package com.wonderlandkid.biliaudio.ui.imports

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BiliVideoLauncherTest {
    @Test
    fun nativeVideoOpensInBilibiliWithoutTryingBrowser() {
        val context = RecordingContext { it.`package` == "tv.danmaku.bili" && it.data?.scheme == "bilibili" }

        assertTrue(openBiliVideo(context, video))
        val request = context.intents.single()
        assertEquals(Intent.ACTION_VIEW, request.action)
        assertEquals("bilibili://video/80433022", request.dataString)
    }

    @Test
    fun internationalAppCanOpenTheWebLinkDirectly() {
        val context = RecordingContext { it.`package` == "com.bilibili.app.in" && it.data?.scheme == "https" }

        assertTrue(openBiliVideo(context, video))
        assertEquals("https://www.bilibili.com/video/BV1GJ411x7h7", context.intents.last().dataString)
        assertTrue(context.intents.all { it.`package` != null })
    }

    @Test
    fun fallsBackToBrowserWhenNeitherClientCanOpenVideo() {
        val context = RecordingContext { it.`package` == null }

        assertTrue(openBiliVideo(context, video))
        assertEquals("https://www.bilibili.com/video/BV1GJ411x7h7", context.intents.last().dataString)
        assertEquals(1, context.intents.count { it.`package` == null })
    }

    @Test
    fun signalsFailureWhenNoAppCanOpenVideo() {
        assertFalse(openBiliVideo(RecordingContext { false }, video))
    }

    private class RecordingContext(private val canOpen: (Intent) -> Boolean) :
        ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        val intents = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            intents += intent
            if (!canOpen(intent)) throw ActivityNotFoundException()
        }
    }

    private val video = BiliVideoInfo(
        bvid = "BV1GJ411x7h7",
        aid = 80433022,
        title = "测试视频",
        coverUrl = "",
        durationMs = 1_000,
        ownerName = "",
        pages = emptyList(),
    )
}
