package com.daijin.voiceext

import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.trimRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 裁剪窗口必须精确到采样点，且任何越界/倒置输入都不能抛异常。 */
class TrimTest {

    /** 1 秒双声道素材，帧数 = 44100。 */
    private fun clip(seconds: Float = 1f, channels: Int = 2): PcmClip {
        val frames = (44100 * seconds).toInt()
        return PcmClip(FloatArray(frames * channels) { it.toFloat() }, 44100, channels)
    }

    @Test
    fun wholeRangeKeepsSameInstance() {
        val c = clip()
        assertTrue(c.trimRange(0f, 0f) === c)
    }

    @Test
    fun endZeroMeansToEnd() {
        val out = clip().trimRange(0.25f, 0f)
        assertEquals(33075, out.samples.size / out.channels)
    }

    @Test
    fun trimsBothEnds() {
        val out = clip().trimRange(0.1f, 0.2f)
        assertEquals(4410, out.samples.size / out.channels)
    }

    @Test
    fun cutsAtExactSampleBoundary() {
        // 0.0002s -> 第 8 帧；0.0004s -> 第 17 帧；共 9 帧，双声道 18 个样本
        val out = clip().trimRange(0.0002f, 0.0004f)
        assertEquals(18, out.samples.size)
    }

    @Test
    fun outOfRangeClampsInsteadOfThrowing() {
        val out = clip().trimRange(-5f, 999f)
        assertEquals(44100, out.samples.size / out.channels)
    }

    @Test
    fun reversedRangeYieldsEmptyNotCrash() {
        val out = clip().trimRange(0.5f, 0.2f)
        assertEquals(0, out.samples.size)
    }

    @Test
    fun beyondEndWithEndZeroYieldsEmpty() {
        val out = clip(0.1f).trimRange(0.25f, 0f)
        assertEquals(0, out.samples.size)
    }

    @Test
    fun monoChannelKeepsSingleTrack() {
        val out = clip(channels = 1).trimRange(0f, 0.5f)
        assertEquals(22050, out.samples.size)
        assertEquals(1, out.channels)
    }
}
