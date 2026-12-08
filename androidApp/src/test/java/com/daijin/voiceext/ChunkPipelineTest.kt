package com.daijin.voiceext

import com.daijin.voiceext.core.audio.DiskOverlapAdder
import com.daijin.voiceext.core.audio.OverlapAdder
import com.daijin.voiceext.core.dsp.Spectrogram
import com.daijin.voiceext.core.dsp.Stft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

class ChunkPipelineTest {

    /** 磁盘 mmap 累加器与堆内版结果一致（常数信号重建）。 */
    @Test
    fun diskAdderMatchesHeapAdder() {
        val total = 44100
        val chunk = 8820
        val step = chunk / 2
        val window = OverlapAdder.hannWindow(chunk)
        val data = FloatArray(chunk * 2) { if (it % 2 == 0) 0.4f else -0.3f }

        val heap = OverlapAdder(total, 2, 44100)
        val dir = File(System.getProperty("java.io.tmpdir"), "ola_test_${System.nanoTime()}")
        val disk = DiskOverlapAdder(total, 2, 44100, dir, "t")
        try {
            var start = 0
            while (start < total) {
                heap.addChunk(start, data, window)
                disk.addChunk(start, data, window)
                start += step
            }
            val h = heap.finish()
            val d = disk.finish()
            for (i in h.samples.indices) {
                assertEquals(h.samples[i], d.samples[i], 1e-5f)
            }
        } finally {
            disk.close()
            dir.deleteRecursively()
        }
    }

    /** MDX 逐块局部 STFT：257 帧取前 256 帧重建整块，内部误差极小。 */
    @Test
    fun chunkLocalStftReconstructs() {
        val chunkSamples = 256 * 1024
        val signal = FloatArray(chunkSamples) {
            (0.5 * sin(2.0 * Math.PI * 440 * it / 44100)).toFloat()
        }
        val stft = Stft(6144, 1024)
        val spec = stft.analyze(signal)
        assertEquals(257, spec.frames)
        val re = Array(3072) { b -> FloatArray(256) { f -> spec.re[b][f] } }
        val im = Array(3072) { b -> FloatArray(256) { f -> spec.im[b][f] } }
        val out = stft.synthesize(Spectrogram(re, im, 256, 3072), chunkSamples)
        var maxErr = 0f
        for (i in 6144 until chunkSamples - 6144) {
            maxErr = maxOf(maxErr, abs(signal[i] - out[i]))
        }
        assertTrue("maxErr=$maxErr", maxErr < 2e-3f)
    }

    /** 磁盘累加器重叠区交叉淡化：两段不同常数拼接，重叠区平滑过渡。 */
    @Test
    fun diskAdderBlendsOverlap() {
        val total = 20000
        val chunk = 10000
        val step = 7500
        val window = OverlapAdder.hannWindow(chunk)
        val dir = File(System.getProperty("java.io.tmpdir"), "ola_blend_${System.nanoTime()}")
        val adder = DiskOverlapAdder(total, 1, 44100, dir, "b")
        try {
            val a = FloatArray(chunk) { 1f }
            val b = FloatArray(chunk) { 0f }
            adder.addChunk(0, a, window)
            adder.addChunk(step, b, window)
            val out = adder.finish()
            // 重叠区 [7500,10000) 内应单调不增（1→0 交叉淡化）
            var prev = 2f
            for (i in 7600 until 9900) {
                assertTrue(out.samples[i] <= prev + 1e-4f)
                prev = out.samples[i]
            }
            assertTrue(out.samples[8700] in 0.2f..0.8f)
        } finally {
            adder.close()
            dir.deleteRecursively()
        }
    }
}