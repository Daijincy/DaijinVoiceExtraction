package com.daijin.voiceext.core.audio

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * 磁盘 mmap 版重叠相加器：累加缓冲放 off-heap 映射文件，
 * 不占 Java 堆——多轨长音频在 8GB 设备上不再 OOM。
 * 用法与 [OverlapAdder] 相同；用完必须 [close]。
 */
class DiskOverlapAdder(
    private val totalFrames: Int,
    private val channels: Int,
    private val sampleRate: Int,
    dir: File,
    name: String,
) : Closeable {

    private val sumFile = File(dir, "$name.sum")
    private val weightFile = File(dir, "$name.weight")
    private val sumRaf: RandomAccessFile
    private val weightRaf: RandomAccessFile
    private val sumChannel: FileChannel
    private val weightChannel: FileChannel
    private val sum: FloatBuffer
    private val weight: FloatBuffer

    init {
        dir.mkdirs()
        sumRaf = RandomAccessFile(sumFile, "rw")
        weightRaf = RandomAccessFile(weightFile, "rw")
        sumChannel = sumRaf.channel
        weightChannel = weightRaf.channel
        sum = map(sumChannel, totalFrames.toLong() * channels * 4)
        weight = map(weightChannel, totalFrames.toLong() * 4)
    }

    private fun map(channel: FileChannel, bytes: Long): FloatBuffer {
        val buf: MappedByteBuffer = channel.map(FileChannel.MapMode.READ_WRITE, 0, bytes)
        return buf.order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    fun addChunk(startFrame: Int, chunk: FloatArray, window: FloatArray) {
        val frames = window.size
        for (f in 0 until frames) {
            val dstFrame = startFrame + f
            if (dstFrame >= totalFrames) break
            val w = window[f]
            val dst = dstFrame * channels
            val src = f * channels
            for (c in 0 until channels) {
                val i = dst + c
                sum.put(i, sum.get(i) + chunk[src + c] * w)
            }
            weight.put(dstFrame, weight.get(dstFrame) + w)
        }
    }

    /** 归一化输出为堆内 PcmClip（一次一条轨，写完即释放）。 */
    fun finish(): PcmClip {
        val out = FloatArray(totalFrames * channels)
        for (i in out.indices) {
            val w = weight.get(i / channels)
            val norm = if (w < 1e-6f) 1f else w
            out[i] = sum.get(i) / norm
        }
        return PcmClip(out, sampleRate, channels)
    }

    override fun close() {
        runCatching { sumChannel.close() }
        runCatching { weightChannel.close() }
        runCatching { sumRaf.close() }
        runCatching { weightRaf.close() }
        sumFile.delete()
        weightFile.delete()
    }
}