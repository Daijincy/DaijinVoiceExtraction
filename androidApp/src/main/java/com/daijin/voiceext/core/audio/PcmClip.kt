package com.daijin.voiceext.core.audio

/**
 * 内存中的 PCM 片段。
 *
 * @param samples 交错声道采样（L R L R ...），范围 [-1, 1]
 */
data class PcmClip(
    val samples: FloatArray,
    val sampleRate: Int,
    val channels: Int,
) {
    val durationSec: Float
        get() = if (channels == 0) 0f
        else samples.size.toFloat() / channels / sampleRate

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PcmClip) return false
        return samples.contentEquals(other.samples) &&
            sampleRate == other.sampleRate &&
            channels == other.channels
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + channels
        return result
    }
}
