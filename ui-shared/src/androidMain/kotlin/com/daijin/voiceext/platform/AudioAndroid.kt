package com.daijin.voiceext.platform

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import com.daijin.voiceext.core.audio.PcmClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * MediaExtractor + MediaCodec 同步解码为交错 PCM float（Android 专用，iOS 由 Core ML 桥自带解码）。
 *
 * 沿用原实现的三处闪退修复：
 *  - 原生 FloatArray 倍增扩容，替代装箱 ArrayList<Float>
 *  - 跟踪输出格式：部分设备解码输出采样率/声道数与容器不同
 *  - 支持 FLOAT PCM 输出（KEY_PCM_ENCODING），不再按 short 误读
 * 输入是已拷入沙盒的普通文件路径（选择器负责拷贝）。
 */
class AndroidAudioDecoder {

    suspend fun decode(path: String): DecodedAudio = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            if (!File(path).exists()) error("音频文件不存在")
            extractor.setDataSource(path)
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
                                AudioFormat.ENCODING_PCM_FLOAT
                        }
                        else -> {
                            stallCount = 0
                            if (outIndex >= 0) {
                                val outBuffer = codec.getOutputBuffer(outIndex)
                                if (outBuffer != null && info.size > 0) {
                                    outBuffer.position(info.offset)
                                    outBuffer.limit(info.offset + info.size)
                                    if (floatPcm) {
                                        pcm.append(outBuffer.asFloatBuffer())
                                    } else {
                                        pcm.append(outBuffer.asShortBuffer())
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

        fun append(sb: ShortBuffer) {
            ensure(size + sb.remaining())
            while (sb.hasRemaining()) data[size++] = sb.get() / 32768f
        }

        fun append(fb: FloatBuffer) {
            ensure(size + fb.remaining())
            while (fb.hasRemaining()) data[size++] = fb.get()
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

actual object PlatformAudio {
    /** Android 暂不渲染波形（返回空表，结果页不画波形）。 */
    actual suspend fun waveformPeaks(path: String, buckets: Int): List<Float> = emptyList()

    actual suspend fun durationSec(path: String): Float = withContext(Dispatchers.IO) {
        runCatching {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(path)
                val ms = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                ms / 1000f
            } finally {
                runCatching { mmr.release() }
            }
        }.getOrDefault(0f)
    }

    actual suspend fun decode(path: String): DecodedAudio = AndroidAudioDecoder().decode(path)
}

actual class PlatformPlayer actual constructor() {
    private val player = MediaPlayer()

    actual var onCompletion: (() -> Unit)? = null

    init {
        player.setOnCompletionListener { onCompletion?.invoke() }
    }

    actual fun load(path: String): Boolean = runCatching {
        if (!File(path).exists()) error("文件不存在")
        player.reset()
        player.setDataSource(path)
        player.prepare()
        true
    }.getOrDefault(false)

    actual fun play() {
        runCatching { player.start() }
    }

    actual fun pause() {
        runCatching { if (player.isPlaying) player.pause() }
    }

    actual fun stop() {
        runCatching {
            if (player.isPlaying) {
                player.stop()
                player.reset()
            }
        }
    }

    actual fun release() {
        runCatching { player.release() }
    }

    actual fun seekTo(ms: Int) {
        runCatching { player.seekTo(ms.coerceAtLeast(0)) }
    }

    actual fun currentPositionMs(): Int = runCatching { player.currentPosition }.getOrDefault(0)

    actual fun durationMs(): Int = runCatching { player.duration }.getOrDefault(0)

    actual fun setVolume(volume: Float) {
        runCatching {
            val v = volume.coerceIn(0f, 1f)
            player.setVolume(v, v)
        }
    }
}
