package com.daijin.voiceext.core.audio

/**
 * 按秒裁取 PCM 片段；endSec <= 0 表示到结尾。
 * 起止越界、起止倒置都会收敛成合法区间，绝不抛异常（UI 滑块可能给出反向值）。
 */
fun PcmClip.trimRange(startSec: Float, endSec: Float): PcmClip {
    if (channels <= 0) return this
    val frames = samples.size / channels
    if (frames == 0) return this

    val s = (startSec.coerceAtLeast(0f) * sampleRate).toInt().coerceIn(0, frames)
    val e = if (endSec > 0f) (endSec * sampleRate).toInt().coerceIn(0, frames) else frames
    val to = if (e < s) s else e
    if (s == 0 && to == frames) return this
    return copy(samples = samples.copyOfRange(s * channels, to * channels))
}
