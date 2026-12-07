package com.daijin.voiceext.core.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 解码结果：PCM 片段 + 原始时长（秒）。 */
data class DecodedAudio(
    val clip: PcmClip,
    val durationSec: Float,
)

/**
 * MediaExtractor + MediaCodec 同步解码为交错 PCM float。
 *
 * v0.3 闪退修复：
 *  - 原生 FloatArray 倍增扩容，替代装箱 ArrayList<Float>（4 分钟立体声
 *    装箱约 400MB+，是低内存设备 OOM 闪退的主因之一）
 *  - 跟踪输出格式：部分设备解码输出采样率/声道数与容器不同
 *  - 支持 FLOAT PCM 输出（KEY_PCM_ENCODING），不再按 short 误读
 */
class AudioDecoder(private val context: Context) {

    suspend fun decode(uri: Uri): DecodedAudio = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = selectAudioTrack(extractor)
                ?: throw IllegalStateException("未找到音频轨")
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("无法识别音频格式")
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationSec = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION) / 1_000_000f
            } else 0f

            extractor.selectTrack(trackIndex)
            val codec = MediaCodec.createDecoderByType(mime)
            val pcm = FloatBufferGrowable(initialCapacity = sampleRate * channels * 8)
            var floatPcm = false
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                val timeoutUs = 10_000L
                var inputDone = false
                var outputDone = false
                var stallCount = 0

                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(timeoutUs)
                        if (inIndex >= 0) {
                            val buffer = codec.getInputBuffer(inIndex)!!
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    when (val outIndex = codec.dequeueOutputBuffer(info, timeoutUs)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (inputDone && ++stallCount > 500) outputDone = true
                        }
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            stallCount = 0
                            val of = codec.outputFormat
                            if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                            floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                                of.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                                android.media.AudioFormat.ENCODING_PCM_FLOAT
                        }
                        else -> {
                            stallCount = 0
                            if (outIndex >= 0) {
                                val outBuffer = codec.getOutputBuffer(outIndex)
                                if (outBuffer != null && info.size > 0) {
                                    outBuffer.position(info.offset)
                                    outBuffer.limit(info.offset + info.size)
                                    if (floatPcm) {
                                        val fb = outBuffer.asFloatBuffer()
                                        pcm.append(fb)
                                    } else {
                                        val sb = outBuffer.asShortBuffer()
                                        pcm.append(sb)
                                    }
                                }
                                codec.releaseOutputBuffer(outIndex, false)
                                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                    outputDone = true
                                }
                            }
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }

            val samples = pcm.trimmed()
            check(samples.isNotEmpty()) { "解码结果为空" }
            DecodedAudio(
                clip = PcmClip(samples, sampleRate, channels),
                durationSec = durationSec,
            )
        } finally {
            extractor.release()
        }
    }

    private fun selectAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("audio/")) return i
        }
        return null
    }

    /** 原生 float 增长缓冲：倍增扩容，避免装箱与频繁复制。 */
    private class FloatBufferGrowable(initialCapacity: Int) {
        private var data = FloatArray(initialCapacity.coerceAtLeast(65536))
        private var size = 0

        fun append(sb: java.nio.ShortBuffer) {
            ensure(size + sb.remaining())
            while (sb.hasRemaining()) {
                data[size++] = sb.get() / 32768f
            }
        }

        fun append(fb: java.nio.FloatBuffer) {
            ensure(size + fb.remaining())
            while (fb.hasRemaining()) {
                data[size++] = fb.get()
            }
        }

        fun trimmed(): FloatArray = data.copyOf(size)

        private fun ensure(required: Int) {
            if (required <= data.size) return
            var cap = data.size
            while (cap < required) cap *= 2
            data = data.copyOf(cap)
        }
    }
}