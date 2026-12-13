package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.data.model.*
import java.io.*
import java.security.MessageDigest

internal fun digest(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray()).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

internal data class Song(val album: Album, val track: Track) {
    val page = if (track.hasOwnSource) album.copy(cid = track.sourceCid, page = track.sourcePage) else album
    val start = if (track.hasOwnSource || album.isLocal) 0L else track.playbackStartMs
    val duration = track.durationMs
    val id = "${album.id}-${track.id}-"
    fun key(quality: String): Key {
        val identity = "1:${album.bvid}:${page.cid}:${track.uid}:$start:$duration:$quality"
        return Key(id + digest(identity), duration)
    }
}

internal data class Key(val name: String, val duration: Long)

/** 可丢弃的设备缓存。扫描和在线统计在不同线程提交，清理后拒绝旧任务回写。 */
internal class LoudnessStore(private val dir: File) {
    @Volatile var generation = 0L
        private set

    fun read(key: Key): Slices? {
        val file = File(dir, key.name)
        if (file.length() != 4 + 4 * ((key.duration + 99) / 100)) return null
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                Slices(key.duration).apply {
                    peak = input.readFloat()
                    require(peak.isFinite() && peak >= 0)
                    for (i in power.indices) {
                        power[i] = input.readFloat()
                        require(power[i].isNaN() || (power[i].isFinite() && power[i] >= 0))
                    }
                }
            }
        }.getOrNull()
    }

    @Synchronized fun save(key: Key, slices: Slices, epoch: Long): Boolean {
        if (generation != epoch) return false
        val existing = read(key)
        if (existing?.complete == true) return true
        if (existing != null) slices.merge(existing)
        dir.mkdirs()
        val tmp = File(dir, ".pending")
        DataOutputStream(tmp.outputStream().buffered()).use { out ->
            out.writeFloat(slices.peak)
            for (p in slices.power) out.writeFloat(p)
        }
        if (!tmp.renameTo(File(dir, key.name))) throw IOException("loudness cache write failed")
        return slices.complete
    }

    fun bytes() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    @Synchronized fun remove(song: Song) {
        generation++
        dir.listFiles()?.filter { it.name.startsWith(song.id) }?.forEach { it.delete() }
    }

    @Synchronized fun clear() {
        generation++
        dir.listFiles()?.forEach { it.delete() }
    }

    @Synchronized fun prune(albumIds: Set<Long>) {
        dir.listFiles()?.forEach { file ->
            val album = file.name.substringBefore('-').toLongOrNull()
            if (album != null && album !in albumIds) file.delete()
        }
    }
}
