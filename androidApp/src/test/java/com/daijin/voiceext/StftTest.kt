package com.daijin.voiceext

import com.daijin.voiceext.core.dsp.Stft
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class StftTest {

    @Test
    fun analysisSynthesisReconstructsRandomSignal() {
        val random = Random(1)
        val n = 44100 // 1 秒
        val signal = FloatArray(n) { random.nextFloat() * 2 - 1 }
        val stft = Stft(6144, 1024)
        val spec = stft.analyze(signal)
        val rebuilt = stft.synthesize(spec, n)
        var maxErr = 0f
        // 跳过首尾各一窗（补边区域），内部必须近乎精确
        for (i in 6144 until n - 6144) {
            maxErr = maxOf(maxErr, abs(signal[i] - rebuilt[i]))
        }
        assertTrue("maxErr=$maxErr", maxErr < 2e-3f)
    }

    @Test
    fun reconstructsSineWithMdxParameters() {
        val n = 44100 * 2
        val signal = FloatArray(n) { (0.5 * sin(2.0 * Math.PI * 440 * it / 44100)).toFloat() }
        val stft = Stft(6144, 1024)
        val rebuilt = stft.synthesize(stft.analyze(signal), n)
        var energy = 0.0
        var errEnergy = 0.0
        for (i in 6144 until n - 6144) {
            val e = signal[i] - rebuilt[i]
            errEnergy += e * e
            energy += signal[i].toDouble() * signal[i]
        }
        val snrDb = 10 * kotlin.math.log10(energy / errEnergy.coerceAtLeast(1e-20))
        assertTrue("SNR=$snrDb dB", snrDb > 60)
    }

    @Test
    fun truncatedBinsSynthesizeWithoutCrash() {
        // MDX 只回传前 3072 个 bin（少于 3073），synthesize 必须容忍
        val stft = Stft(6144, 1024)
        val signal = FloatArray(22050) { 0.1f }
        val spec = stft.analyze(signal)
        val trimmedRe = Array(3072) { spec.re[it] }
        val trimmedIm = Array(3072) { spec.im[it] }
        val out = stft.synthesize(
            com.daijin.voiceext.core.dsp.Spectrogram(trimmedRe, trimmedIm, spec.frames, 3072),
            signal.size,
        )
        assertTrue(out.size == signal.size)
        // DC 信号丢一个最高 bin 影响可忽略
        var maxErr = 0f
        for (i in 6144 until signal.size - 6144) {
            maxErr = maxOf(maxErr, abs(signal[i] - out[i]))
        }
        assertTrue("maxErr=$maxErr", maxErr < 1e-3f)
    }
}