package com.wonderlandkid.biliaudio.ui.library

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.coverSeed
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** 先用本机已知颜色排一次，缺图异步补齐，避免每解码一张就让整面墙移动。 */
internal suspend fun albumColors(
    context: Context,
    albums: List<Album>,
    onCached: suspend (Map<Long, Int>) -> Unit,
): Map<Long, Int> = coroutineScope {
    val prefs = context.getSharedPreferences("wall_colors", Context.MODE_PRIVATE)
    val cached = mutableMapOf<Long, Int>()
    val missing = withContext(Dispatchers.IO) {
        albums.mapNotNull { album ->
            val model = album.coverModel() ?: return@mapNotNull null
            val stamp = "${model.hashCode()}/${(model as? File)?.lastModified()}"
            val stored = prefs.getString(album.id.toString(), null)?.takeIf { it.startsWith("$stamp:") }
            val color = stored?.substringAfter(':')?.toIntOrNull()
            if (color == null) Triple(album.id, model, stamp) else {
                cached[album.id] = color
                null
            }
        }
    }
    if (missing.isEmpty()) return@coroutineScope cached
    onCached(cached)
    val gate = Semaphore(3)
    val edit = prefs.edit()
    val fresh = missing.map { (id, model, stamp) ->
        async(Dispatchers.IO) {
            gate.withPermit {
                coverSeed(context, model)?.let { color ->
                    edit.putString(id.toString(), "$stamp:$color")
                    id to color
                }
            }
        }
    }.awaitAll().filterNotNull()
    edit.apply()
    cached + fresh
}
