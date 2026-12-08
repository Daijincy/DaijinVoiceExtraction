package com.daijin.voiceext

import com.daijin.voiceext.core.dsp.Fft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class FftTest {

    @Test
    fun impulseTransformsToFlatSpectrum() {
        for (n in intArrayOf(256, 2048, 6144)) {
            val re = DoubleArray(n)
            val im = DoubleArray(n)
            re[0] = 1.0
            Fft.forward(re, im)
            for (k in 0 until n) {
                assertEquals("n=$n k=$k re", 1.0, re[k], 1e-9)
                assertEquals("n=$n k=$k im", 0.0, im[k], 1e-9)
            }
        }
    }

    @Test
    fun roundTripPreservesSignal() {
        val random = Random(42)
        for (n in intArrayOf(256, 2048, 6144)) {
            val re = DoubleArray(n) { random.nextDouble(-1.0, 1.0) }
            val im = DoubleArray(n) { random.nextDouble(-1.0, 1.0) }
            val origRe = re.copyOf()
            val origIm = im.copyOf()
            Fft.forward(re, im)
            Fft.inverse(re, im)
            for (i in 0 until n) {
                assertEquals("n=$n i=$i re", origRe[i], re[i], 1e-9)
                assertEquals("n=$n i=$i im", origIm[i], im[i], 1e-9)
            }
        }
    }

    @Test
    fun pureSinePeaksAtExpectedBin() {
        val n = 2048
        val bin = 100
        val re = DoubleArray(n) { sin(2.0 * Math.PI * bin * it / n) }
        val im = DoubleArray(n)
        Fft.forward(re, im)
        var maxBin = 0
        var maxMag = 0.0
        for (k in 0 until n / 2) {
            val mag = re[k] * re[k] + im[k] * im[k]
            if (mag > maxMag) {
                maxMag = mag
                maxBin = k
            }
        }
        assertEquals(bin, maxBin)
        // 能量应集中在峰值 bin（泄漏极小）
        var total = 0.0
        for (k in 0 until n / 2) total += re[k] * re[k] + im[k] * im[k]
        assertTrue(maxMag / total > 0.99)
    }

    @Test
    fun radix3MatchesNaiveDft() {
        val n = 6144 / 8 // 768 = 3 * 256
        val random = Random(7)
        val x = DoubleArray(n) { random.nextDouble(-1.0, 1.0) }
        val re = x.copyOf()
        val im = DoubleArray(n)
        Fft.forward(re, im)
        // 抽查若干 bin 与朴素 DFT 对比
        for (k in intArrayOf(0, 1, 37, 256, 383, 767)) {
            var sr = 0.0
            var si = 0.0
            for (t in 0 until n) {
                val ang = -2.0 * Math.PI * k * t / n
                sr += x[t] * cos(ang)
                si += x[t] * sin(ang)
            }
            assertEquals("bin $k re", sr, re[k], 1e-6)
            assertEquals("bin $k im", si, im[k], 1e-6)
        }
    }
}