package com.daijin.voiceext

import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.trimRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 裁剪窗口必须精确到采样点，且边界不越界。 */
class TrimTest {

    private fun clip(frames: Int, channels: Int = 2) =
        PcmClip(FloatArray(frames * channels) { it.toFloat() }, 44100, channels)

    @Test
    fun wholeRangeKeepsSameInstance() {
        val c = clip(1000)
        assertTrue(c.trimRange(0f, 0f) === c)
    }

    @Test
    fun endZeroMeansToEnd() {
        val out = clip(1000).trimRange(0.25f, 0f)
        assertEquals(33075, out.sampleRate)
        assertEquals(750, out.samples.size / out.channels)
    }

    @Test
    fun trimsBothEnds() {
        val out = clip(1000).trimRange(0.1f, 0.2f)
        assertEquals(4410, out.samples.size / out.channels)
    }

    @Test
    fun centerChannelsOfStereo() {
        val out = clip(10).trimRange(0.0002f, 0.0004f)
        // 起始帧 8，结束帧 17 -> 9 帧 * 2 声道
        assertEquals(18, out.samples.size)
    }

    @Test
    fun outOfRangeClamps() {
        val out = clip(100).trimRange(-5f, 999f)
        assertEquals(100, out.samples.size / out.channels)
    }

    @Test
    fun reversedRangeYieldsEmptyNotCrash() {
        val out = clip(100).trimRange(0.5f, 0.2f)
        assertEquals(0, out.samples.size)
    }

    @Test
    fun effectiveDurationRespectsTrim() {
        val src = com.daijin.voiceext.core.model.AudioSource(
            uri = android.net.Uri.EMPTY,
            displayName = "a.mp3",
            sizeBytes = 1,
            durationSec = 120f,
            sampleRate = 44100,
            channels = 2,
            trimStartSec = 30f,
            trimEndSec = 60f,
        )
        assertEquals(30f, src.effectiveDurationSec, 0.01f)
        assertTrue(src.isTrimmed)
    }
}
