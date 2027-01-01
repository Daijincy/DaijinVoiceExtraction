package com.daijin.voiceext.core.dsp

import com.daijin.voiceext.core.audio.PcmClip
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * 窗函数 sinc 重采样（16 瓣 Kaiser 近似 Hann 窗），禁止线性插值。
 * 相位周期预计算核：src/dst 约分后分母即相位周期，内层只剩乘加。
 */
object Resampler {

    fun resample(clip: PcmClip, targetRate: Int): PcmClip {
        if (clip.sampleRate == targetRate || clip.samples.isEmpty()) return clip
        val srcRate = clip.sampleRate
        val channels = clip.channels
        val srcFrames = clip.samples.size / channels
        val dstFrames = (srcFrames.toLong() * targetRate / srcRate).toInt()
        if (dstFrames == 0) return PcmClip(FloatArray(0), targetRate, channels)

        val g = gcd(srcRate, targetRate)
        val phases = targetRate / g
        val phaseStride = srcRate / g
        val ratio = srcRate.toDouble() / targetRate
        val fc = 0.5 / max(1.0, ratio)
        val halfWidth = ceil(16.0 / (2 * fc)).toInt()
        val taps = 2 * halfWidth

        // kernels[phase][tap]，对应源偏移 center + (tap - halfWidth + 1)
        val kernels = Array(phases) { p ->
            val t = p * ratio
            val frac = t - floor(t)
            DoubleArray(taps) { k ->
                val j = k - halfWidth + 1
                val x = frac - j
                val arg = 2 * fc * x
                val sinc = if (kotlin.math.abs(arg) < 1e-9) 1.0
                else sin(PI * arg) / (PI * arg)
                val win = 0.5 + 0.5 * cos(PI * x / halfWidth)
                2 * fc * sinc * win
            }
        }
        val centers = IntArray(phases) { p -> floor(p * ratio).toInt() }

        val out = FloatArray(dstFrames * channels)
        for (c in 0 until channels) {
            for (i in 0 until dstFrames) {
                val p = i % phases
                val base = (i / phases) * phaseStride + centers[p]
                val kernel = kernels[p]
                var acc = 0.0
                for (k in 0 until taps) {
                    val j = base + (k - halfWidth + 1)
                    if (j in 0 until srcFrames) {
                        acc += clip.samples[j * channels + c].toDouble() * kernel[k]
                    }
                }
                out[i * channels + c] = acc.toFloat()
            }
        }
        return PcmClip(out, targetRate, channels)
    }

    /** 单声道转立体声（复制）；多于 2 声道取前两声道。 */
    fun toStereo(clip: PcmClip): PcmClip {
        when (clip.channels) {
            2 -> return clip
            1 -> {
                val out = FloatArray(clip.samples.size * 2)
                for (i in clip.samples.indices) {
                    out[2 * i] = clip.samples[i]
                    out[2 * i + 1] = clip.samples[i]
                }
                return PcmClip(out, clip.sampleRate, 2)
            }
            else -> {
                val frames = clip.samples.size / clip.channels
                val out = FloatArray(frames * 2)
                for (i in 0 until frames) {
                    out[2 * i] = clip.samples[i * clip.channels]
                    out[2 * i + 1] = clip.samples[i * clip.channels + 1]
                }
                return PcmClip(out, clip.sampleRate, 2)
            }
        }
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}