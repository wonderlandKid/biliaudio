package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue

/** 音频线程只做有界复制。队列满时丢弃分析片段，不能阻塞播放或把缺口计为静音。 */
internal class LiveAnalysis(
    scope: CoroutineScope,
    private val store: LoudnessStore,
    private val progress: (Key, Int) -> Unit,
) {
    // 单曲循环可能复用原来的 MediaItem，不再打开数据源。
    private val recent = java.util.concurrent.ConcurrentHashMap<Key, Measurement>()
    fun completed(key: Key) = recent[key]
    fun clear() = recent.clear()

    private class Packet {
        lateinit var key: Key
        lateinit var format: Pcm
        var time = 0L
        var epoch = 0L
        var data = ByteBuffer.allocate(0)
    }
    private val pool = ConcurrentLinkedQueue<Packet>().apply { repeat(64) { add(Packet()) } }
    private val input = Channel<Packet>(64)

    fun offer(key: Key, data: ByteBuffer, position: Long, pcm: Pcm) {
        if (data.remaining() > 1_048_576 || recent.containsKey(key)) return
        val p = pool.poll() ?: return
        p.key = key
        p.time = position
        p.format = pcm
        p.epoch = store.generation
        if (p.data.capacity() < data.remaining()) p.data = ByteBuffer.allocate(data.remaining()).order(ByteOrder.LITTLE_ENDIAN)
        val start = data.position()
        p.data.clear()
        p.data.put(data)
        data.position(start)
        p.data.flip()
        if (!input.trySend(p).isSuccess) pool.add(p)
    }

    init {
        scope.launch(Dispatchers.IO) {
            var current: Key? = null
            var meter: Meter? = null
            var epoch = -1L
            var dirty = false
            var last = 0L
            fun commit() {
                val key = current ?: return
                val slices = meter?.slices ?: return
                if (!dirty || epoch != store.generation) return
                val complete = store.save(key, slices, epoch)
                if (epoch != store.generation) return
                progress(key, if (complete) 100 else slices.power.count { it.isFinite() } * 100 / slices.power.size)
                dirty = false
                last = System.nanoTime()
                if (complete) {
                    if (recent.size >= 32) recent.keys.firstOrNull()?.let { recent.remove(it) }
                    measure(listOf(slices))?.let { recent[key] = it }
                    meter = null
                }
            }
            while (isActive) {
                val packet = if (dirty) withTimeoutOrNull(800) { input.receive() } else input.receive()
                try {
                    if (packet == null) {
                        commit()
                        continue
                    }
                    if (packet.epoch != store.generation) continue
                    if (packet.key != current || epoch != packet.epoch) {
                        commit()
                        epoch = packet.epoch
                        current = packet.key
                        val slices = store.read(packet.key) ?: Slices(packet.key.duration)
                        meter = if (slices.complete) null else Meter(slices)
                        last = System.nanoTime()
                    }
                    val active = meter ?: continue
                    active.accept(packet.data, 0, packet.data.remaining(), packet.time, packet.format)
                    dirty = true
                    if (System.nanoTime() - last >= 5_000_000_000L ||
                        packet.time + packet.data.remaining()/packet.format.stride*1_000_000L/packet.format.rate >= packet.key.duration*1000 - 100
                    ) commit()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    dirty = false
                    current = null
                    Diag.log("Play", "loudness analysis failed ${e.javaClass.simpleName}")
                } finally {
                    if (packet != null) pool.add(packet)
                }
            }
        }
    }
}
