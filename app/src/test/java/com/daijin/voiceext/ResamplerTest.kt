package com.daijin.voiceext

import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.dsp.Resampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class ResamplerTest {

    @Test
    fun sameRateIsIdentity() {
        val clip = PcmClip(floatArrayOf(0.1f, -0.2f, 0.3f, 0.4f), 44100, 2)
        val out = Resampler.resample(clip, 44100)
        assertTrue(out === clip)
    }

    @Test
    fun lengthRatioIsCorrect() {
        val n = 48000
        val clip = PcmClip(FloatArray(n), 48000, 1)
        val out = Resampler.resample(clip, 44100)
        assertEquals(44100, out.samples.size)
        assertEquals(44100, out.sampleRate)
    }

    @Test
    fun dcIsPreserved() {
        val n = 48000
        val clip = PcmClip(FloatArray(n) { 0.7f }, 48000, 1)
        val out = Resampler.resample(clip, 44100)
        var maxErr = 0f
        for (i in 100 until out.samples.size - 100) {
            maxErr = maxOf(maxErr, abs(out.samples[i] - 0.7f))
        }
        assertTrue("maxErr=$maxErr", maxErr < 1e-3f)
    }

    @Test
    fun sineFrequencyIsPreserved() {
        // 440Hz 正弦 48k → 44.1k，与目标栅格上的理想正弦做相关
        val srcRate = 48000
        val dstRate = 44100
        val seconds = 1
        val src = FloatArray(srcRate * seconds) {
            (0.6 * sin(2.0 * Math.PI * 440 * it / srcRate)).toFloat()
        }
        val out = Resampler.resample(PcmClip(src, srcRate, 1), dstRate)
        var dot = 0.0
        var refE = 0.0
        var outE = 0.0
        for (i in 200 until out.samples.size - 200) {
            val ref = 0.6 * sin(2.0 * Math.PI * 440 * i / dstRate)
            dot += ref * out.samples[i]
            refE += ref * ref
            outE += out.samples[i].toDouble() * out.samples[i]
        }
        val corr = dot / kotlin.math.sqrt(refE * outE)
        assertTrue("corr=$corr", corr > 0.999)
    }

    @Test
    fun monoToStereoDuplicates() {
        val clip = PcmClip(floatArrayOf(0.5f, -0.5f), 44100, 1)
        val out = Resampler.toStereo(clip)
        assertEquals(2, out.channels)
        assertEquals(4, out.samples.size)
        assertEquals(0.5f, out.samples[0], 0f)
        assertEquals(0.5f, out.samples[1], 0f)
        assertEquals(-0.5f, out.samples[2], 0f)
    }
}