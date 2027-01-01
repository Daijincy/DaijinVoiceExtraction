package com.daijin.voiceext.core.audio

import com.daijin.voiceext.platform.PlatformFs
import kotlin.math.roundToInt

/** 把 PCM 片段封装为 16-bit PCM WAV 文件（跨平台：整包字节写盘）。 */
object WavWriter {

    fun write(path: String, clip: PcmClip) {
        val dataBytes = pcm16Bytes(clip.samples)
        val dataSize = dataBytes.size
        val byteRate = clip.sampleRate * clip.channels * 2
        val blockAlign = clip.channels * 2

        val out = ByteArray(44 + dataSize)
        // RIFF header
        putAscii(out, 0, "RIFF")
        putIntLE(out, 4, 36 + dataSize)
        putAscii(out, 8, "WAVE")
        // fmt chunk
        putAscii(out, 12, "fmt ")
        putIntLE(out, 16, 16)
        putShortLE(out, 20, 1) // PCM
        putShortLE(out, 22, clip.channels)
        putIntLE(out, 24, clip.sampleRate)
        putIntLE(out, 28, byteRate)
        putShortLE(out, 32, blockAlign)
        putShortLE(out, 34, 16) // bits per sample
        // data chunk
        putAscii(out, 36, "data")
        putIntLE(out, 40, dataSize)
        dataBytes.copyInto(out, 44)
        PlatformFs.writeBytes(path, out)
    }

    private fun pcm16Bytes(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val clamped = samples[i].coerceIn(-1f, 1f)
            val pcm = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767)
            out[i * 2] = (pcm and 0xFF).toByte()
            out[i * 2 + 1] = ((pcm shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun putAscii(out: ByteArray, at: Int, s: String) {
        for (i in s.indices) out[at + i] = s[i].code.toByte()
    }

    private fun putIntLE(out: ByteArray, at: Int, value: Int) {
        out[at] = (value and 0xFF).toByte()
        out[at + 1] = ((value shr 8) and 0xFF).toByte()
        out[at + 2] = ((value shr 16) and 0xFF).toByte()
        out[at + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun putShortLE(out: ByteArray, at: Int, value: Int) {
        out[at] = (value and 0xFF).toByte()
        out[at + 1] = ((value shr 8) and 0xFF).toByte()
    }
}
