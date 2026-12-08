package com.daijin.voiceext.core.audio

/** 按秒裁取 PCM 片段；end<=0 表示到结尾。裁剪越界自动收敛。 */
fun PcmClip.trimRange(startSec: Float, endSec: Float): PcmClip {
    if (channels <= 0) return this
    val frames = samples.size / channels
    if (frames == 0) return this
    val s = (startSec.coerceAtLeast(0f) * sampleRate).toInt().coerceIn(0, frames)
    val e = if (endSec > 0f) (endSec * sampleRate).toInt().coerceIn(s, frames) else frames
    if (s == 0 && e == frames) return this
    return copy(samples = samples.copyOfRange(s * channels, e * channels))
}
