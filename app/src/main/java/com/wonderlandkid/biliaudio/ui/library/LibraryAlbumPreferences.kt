package com.wonderlandkid.biliaudio.ui.library

import android.content.Context

internal enum class LibraryAlbumSort(val label: String) {
    TITLE("标题"), ARTIST("艺术家"), RECENT_PLAYED("最近播放"),
    RECENT_ADDED("最近添加"), SHUFFLE("随机"), COLOR("颜色")
}

internal enum class AlbumLayout(val label: String, val columns: Int) {
    LIST("列表", 1), STANDARD("标准墙", 3), DENSE("沉浸墙 · 4 列", 4), SMALL("沉浸墙 · 5 列", 5)
}

internal data class WallPreferences(
    val layout: AlbumLayout = AlbumLayout.STANDARD,
    val sort: LibraryAlbumSort = LibraryAlbumSort.TITLE,
    val seed: Long = 0,
)

internal class WallStore(context: Context) {
    private val prefs = context.getSharedPreferences("album_wall", Context.MODE_PRIVATE)

    fun load() = WallPreferences(
        AlbumLayout.entries.find { it.name == prefs.getString("layout", null) } ?: AlbumLayout.STANDARD,
        LibraryAlbumSort.entries.find { it.name == prefs.getString("sort", null) } ?: LibraryAlbumSort.TITLE,
        prefs.getLong("seed", 0),
    )

    fun save(value: WallPreferences) {
        prefs.edit().putString("layout", value.layout.name).putString("sort", value.sort.name)
            .putLong("seed", value.seed).apply()
    }
}
