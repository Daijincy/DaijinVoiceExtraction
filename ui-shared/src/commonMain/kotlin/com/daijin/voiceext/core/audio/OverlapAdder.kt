package com.daijin.voiceext.core.audio

import kotlin.math.cos
import kotlin.math.PI

/**
 * 分块重叠相加器：对每个块加 Hann 窗，累加后除以窗权，消除接缝。
 * 声道交错存储。
 */
class OverlapAdder(
    private val totalFrames: Int,
    private val channels: Int,
    private val sampleRate: Int,
) {
    private val sum = FloatArray(totalFrames * channels)
    private val weight = FloatArray(totalFrames)

    fun addChunk(startFrame: Int, chunk: FloatArray, window: FloatArray) {
        val frames = window.size
        for (f in 0 until frames) {
            val dstFrame = startFrame + f
            if (dstFrame >= totalFrames) break
            val w = window[f]
            val dst = dstFrame * channels
            val src = f * channels
            for (c in 0 until channels) {
                sum[dst + c] += chunk[src + c] * w
            }
            weight[dstFrame] += w
        }
    }

    fun finish(): PcmClip {
        val out = FloatArray(sum.size)
        for (i in sum.indices) {
            val frame = i / channels
            val w = if (weight[frame] < 1e-6f) 1f else weight[frame]
            out[i] = sum[i] / w
        }
        return PcmClip(out, sampleRate, channels)
    }

    companion object {
        /** 周期 Hann 窗。 */
        fun hannWindow(size: Int): FloatArray = FloatArray(size) { i ->
            val phase = 2.0 * PI * i / (size - 1)
            (0.5 * (1 - cos(phase))).toFloat()
        }
    }
}
