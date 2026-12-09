package com.daijin.voiceext.core.dsp

import kotlin.math.cos

/**
 * 频谱：re/im[bin][frame]，bins = nFft/2+1（synthesize 允许更少的 bins，缺失视为 0）。
 */
class Spectrogram(
    val re: Array<FloatArray>,
    val im: Array<FloatArray>,
    val frames: Int,
    val bins: Int,
)

/**
 * STFT / iSTFT：周期 Hann 窗，center 反射补边。
 * 合成端再做一次窗 + 窗平方归一（weighted OLA），保证任意 hop 下精确重建。
 */
class Stft(val nFft: Int, val hop: Int) {

    val bins: Int = nFft / 2 + 1
    private val window = FloatArray(nFft) { i ->
        (0.5 - 0.5 * cos(2.0 * Math.PI * i / nFft)).toFloat()
    }

    // 复用缓冲（v0.8 性能：避免每块数 MB 的重复分配）。
    // 注意：同一实例非线程安全，流水线请为备料/合成各建一个实例。
    private var sOut = DoubleArray(0)
    private var sNorm = DoubleArray(0)
    private val bufR = DoubleArray(nFft)
    private val bufI = DoubleArray(nFft)

    fun frameCount(sampleCount: Int): Int = sampleCount / hop + 1

    fun analyze(mono: FloatArray): Spectrogram {
        val t = frameCount(mono.size)
        val re = Array(bins) { FloatArray(t) }
        val im = Array(bins) { FloatArray(t) }
        analyzeInto(mono, re, im, t)
        return Spectrogram(re, im, t, bins)
    }

    /**
     * 把频谱写入调用方提供的数组（v0.8：避免复用内部缓冲导致 L/R 互相覆盖）。
     * 调用方须保证 re/im 行数与 bins 一致、列数 ≥ frames，否则按缺省安全裁剪。
     */
    fun analyzeInto(mono: FloatArray, re: Array<FloatArray>, im: Array<FloatArray>, frames: Int = frameCount(mono.size)) {
        val rows = minOf(bins, re.size, im.size)
        val t = frames
        val half = nFft / 2
        val n = mono.size
        for (f in 0 until t) {
            val start = f * hop - half
            for (i in 0 until nFft) {
                val idx = start + i
                val s = when {
                    idx < 0 -> if (-idx < n) mono[-idx] else 0f
                    idx >= n -> {
                        val mirror = 2 * n - 2 - idx
                        if (mirror in 0 until n) mono[mirror] else 0f
                    }
                    else -> mono[idx]
                }
                bufR[i] = (s * window[i]).toDouble()
                bufI[i] = 0.0
            }
            Fft.forward(bufR, bufI)
            for (b in 0 until rows) {
                if (f < re[b].size) re[b][f] = bufR[b].toFloat()
                if (f < im[b].size) im[b][f] = bufI[b].toFloat()
            }
        }
    }

    fun synthesize(spec: Spectrogram, length: Int): FloatArray {
        val need = length + nFft
        if (sOut.size < need) {
            sOut = DoubleArray(need)
            sNorm = DoubleArray(need)
        } else {
            java.util.Arrays.fill(sOut, 0, need, 0.0)
            java.util.Arrays.fill(sNorm, 0, need, 0.0)
        }
        val out = sOut
        val norm = sNorm
        for (f in 0 until spec.frames) {
            for (b in 0 until nFft) {
                val src = if (b < bins) b else nFft - b
                if (src < spec.bins) {
                    val sign = if (b < bins) 1.0 else -1.0
                    bufR[b] = spec.re[src][f].toDouble()
                    bufI[b] = sign * spec.im[src][f].toDouble()
                } else {
                    bufR[b] = 0.0
                    bufI[b] = 0.0
                }
            }
            Fft.inverse(bufR, bufI)
            val start = f * hop
            for (i in 0 until nFft) {
                val w = window[i].toDouble()
                out[start + i] += bufR[i] * w
                norm[start + i] += w * w
            }
        }
        val half = nFft / 2
        return FloatArray(length) { i ->
            val d = norm[i + half]
            (if (d < 1e-8) out[i + half] else out[i + half] / d).toFloat()
        }
    }
}