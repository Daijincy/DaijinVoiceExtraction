package com.daijin.voiceext.core.audio

import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** 把 PCM 片段封装为 16-bit PCM WAV 文件。 */
object WavWriter {

    fun write(file: File, clip: PcmClip) = write(file.absolutePath, clip)

    fun write(path: String, clip: PcmClip) {
        val file = File(path)
        file.parentFile?.mkdirs()
        val dataBytes = pcm16Bytes(clip.samples)
        val dataSize = dataBytes.size
        val byteRate = clip.sampleRate * clip.channels * 2
        val blockAlign = clip.channels * 2

        DataOutputStream(FileOutputStream(file)).use { out ->
            // RIFF header
            out.writeBytes("RIFF")
            writeLittleEndianInt(out, 36 + dataSize)
            out.writeBytes("WAVE")

            // fmt chunk
            out.writeBytes("fmt ")
            writeLittleEndianInt(out, 16)
            writeLittleEndianShort(out, 1) // PCM
            writeLittleEndianShort(out, clip.channels)
            writeLittleEndianInt(out, clip.sampleRate)
            writeLittleEndianInt(out, byteRate)
            writeLittleEndianShort(out, blockAlign)
            writeLittleEndianShort(out, 16) // bits per sample

            // data chunk
            out.writeBytes("data")
            writeLittleEndianInt(out, dataSize)
            out.write(dataBytes)
        }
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

    private fun writeLittleEndianInt(out: DataOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 24) and 0xFF)
    }

    private fun writeLittleEndianShort(out: DataOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }
}
