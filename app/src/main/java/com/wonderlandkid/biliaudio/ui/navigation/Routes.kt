package com.wonderlandkid.biliaudio.ui.navigation

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val IMPORT = "import"
    /** 导入页的「归档 / 批量导入」Tab（从备份恢复入口进入） */
    const val IMPORT_ARCHIVE = "import_archive"
    const val LOGIN = "login"
    const val DIAGNOSTICS = "diagnostics"
    const val LYRICS_MANAGEMENT = "lyrics_management"
    const val ALBUM_LYRICS = "album_lyrics/{albumId}"
    fun albumLyrics(albumId: Long) = "album_lyrics/$albumId"

    const val CACHE_MANAGEMENT = "cache_management"
    const val PLAYLISTS = "playlists"
    const val STATS = "stats"
    const val RECENT_ALBUMS = "recent_albums"
    const val MULTI_PAGE_TRACK_EDITOR = "multi-page-tracks/{albumId}"
    fun multiPageTrackEditor(albumId: Long) = "multi-page-tracks/$albumId"

    const val PLAYLIST_DETAIL = "playlist/{playlistId}"
    const val ARG_PLAYLIST_ID = "playlistId"
    fun playlist(playlistId: Long) = "playlist/$playlistId"

    /** 艺术家详情：artistName 由 [artist] 生成（URL 编码）。 */
    const val ARTIST = "artist/{artistName}"
    const val ARG_ARTIST_NAME = "artistName"

    fun artist(artistName: String): String = "artist/" + android.net.Uri.encode(artistName)
    const val PLAYER = "player"
    const val SEARCH = "search"

    const val ALBUM = "album/{albumId}"
    fun album(albumId: Long) = "album/$albumId"

    const val SPLIT_EDITOR = "split/{albumId}"
    fun splitEditor(albumId: Long) = "split/$albumId"

    const val ARG_ALBUM_ID = "albumId"
}
