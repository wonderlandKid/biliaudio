package com.wonderlandkid.biliaudio.player

import android.content.Context

internal object PlaybackSourcePreference {
    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("playback_source", Context.MODE_PRIVATE)

    fun isOnlineFirst(context: Context): Boolean =
        preferences(context).getBoolean("online_first", false)

    fun setOnlineFirst(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean("online_first", enabled).apply()
    }
}
