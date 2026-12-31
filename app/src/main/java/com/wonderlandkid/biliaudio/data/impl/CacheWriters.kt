package com.wonderlandkid.biliaudio.data.impl

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 固定按下载、转换顺序取锁。普通写操作占两段，批量转换时交出下载位。 */
internal class CacheWriters {
    private val download = Mutex()
    private val conversion = Mutex()
    private var lastConverted: String? = null

    suspend fun <T> exclusive(block: suspend () -> T): T =
        download.withLock { conversion.withLock { block() } }

    fun cleanIfIdle(clean: () -> Unit) {
        if (!download.tryLock()) return
        try {
            if (!conversion.tryLock()) return
            try { clean() } finally { conversion.unlock() }
        } finally {
            download.unlock()
        }
    }

    suspend fun <T> write(key: String?, canOverlap: () -> Boolean, block: suspend (suspend () -> Unit) -> T): T {
        val owner = Any()
        download.lock(owner)
        try {
            if (key == null || key == lastConverted || !canOverlap()) conversion.lock(owner)
            return block {
                if (key != null) {
                    if (!conversion.holdsLock(owner)) conversion.lock(owner)
                    lastConverted = key
                    download.unlock(owner)
                }
            }
        } finally {
            if (conversion.holdsLock(owner)) conversion.unlock(owner)
            if (download.holdsLock(owner)) download.unlock(owner)
        }
    }
}
