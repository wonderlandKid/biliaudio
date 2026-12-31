package com.wonderlandkid.biliaudio.ui

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException

internal enum class HiResAvailability(val label: String) {
    CHECKING("正在查询 Hi-Res…"), AVAILABLE("Hi-Res 可下载"),
    UNAVAILABLE("当前账号未获取到 Hi-Res"), UNKNOWN("暂时无法确认 Hi-Res"),
}

internal suspend fun MediaStreamResolver.probeHiRes(album: Album): HiResAvailability = try {
    if (hasHiRes(album)) HiResAvailability.AVAILABLE else HiResAvailability.UNAVAILABLE
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Diag.log("AudioCache", "probe cid=${album.cid} failed ${e.javaClass.simpleName}")
    HiResAvailability.UNKNOWN
}
