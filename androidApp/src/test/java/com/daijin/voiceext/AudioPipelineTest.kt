package com.daijin.voiceext

import com.daijin.voiceext.core.audio.OverlapAdder
import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.WavWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs

class AudioPipelineTest {

    @Test
    fun overlapAddReconstructsConstantSignal() {
        val total = 44100
        val chunk = 8820
        val step = chunk / 2
        val window = OverlapAdder.hannWindow(chunk)
        val adder = OverlapAdder(total, 2, 44100)
        val data = FloatArray(chunk * 2) { if (it % 2 == 0) 0.4f else -0.3f }
        var start = 0
        while (start < total) {
            adder.addChunk(start, data, window)
            start += step
        }
        val out = adder.finish()
        // 首尾一窗内允许边缘误差，内部必须精确
        for (i in chunk until total - chunk) {
            assertEquals(0.4f, out.samples[i * 2], 1e-4f)
            assertEquals(-0.3f, out.samples[i * 2 + 1], 1e-4f)
        }
    }

    @Test
    fun wavHeaderIsWellFormed() {
        val clip = PcmClip(floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f, 0.25f), 44100, 2)
        val file = File.createTempFile("test", ".wav")
        try {
            WavWriter.write(file.absolutePath, clip)
            RandomAccessFile(file, "r").use { raf ->
                val bytes = ByteArray(file.length().toInt())
                raf.readFully(bytes)
                fun str(off: Int, len: Int) = String(bytes, off, len, Charsets.US_ASCII)
                fun le32(off: Int): Int =
                    (bytes[off].toInt() and 0xFF) or
                        ((bytes[off + 1].toInt() and 0xFF) shl 8) or
                        ((bytes[off + 2].toInt() and 0xFF) shl 16) or
                        ((bytes[off + 3].toInt() and 0xFF) shl 24)
                fun le16(off: Int): Int =
                    (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

                assertEquals("RIFF", str(0, 4))
                assertEquals("WAVE", str(8, 4))
                assertEquals("fmt ", str(12, 4))
                assertEquals(16, le32(16))
                assertEquals(1, le16(20)) // PCM
                assertEquals(2, le16(22)) // channels
                assertEquals(44100, le32(24))
                assertEquals(44100 * 2 * 2, le32(28)) // byteRate
                assertEquals(4, le16(32)) // blockAlign
                assertEquals(16, le16(34)) // bits
                assertEquals("data", str(36, 4))
                assertEquals(clip.samples.size * 2, le32(40))
                assertEquals(36 + clip.samples.size * 2, le32(4))
                // 首样本 0 → 0x0000；第二样本 0.5 → ≈16383
                assertEquals(0, le16(44))
                assertTrue(abs(le16(46) - 16383) <= 1)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun pcmClipDuration() {
        val clip = PcmClip(FloatArray(88200), 44100, 2)
        assertEquals(1f, clip.durationSec, 1e-6f)
    }
}