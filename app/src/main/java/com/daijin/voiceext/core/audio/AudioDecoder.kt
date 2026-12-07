package com.daijin.voiceext.core.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ShortBuffer

/** 解码结果：PCM 片段 + 原始时长（秒）。 */
data class DecodedAudio(
    val clip: PcmClip,
    val durationSec: Float,
)

/**
 * 用 MediaExtractor + MediaCodec 同步解码音频为交错 PCM float。
 *
 * TODO(v1): 接入重采样到 44.1kHz（当前保留源采样率，模型侧按 44.1k 训练，
 *  正式版必须在解码后做 sinc 重采样，禁止线性插值）。
 */
class AudioDecoder(private val context: Context) {

    suspend fun decode(uri: Uri): DecodedAudio = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val trackIndex = selectAudioTrack(extractor)
            ?: throw IllegalStateException("未找到音频轨")
        val format = extractor.getTrackFormat(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)
            ?: throw IllegalStateException("无法识别音频格式")
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val durationSec = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            format.getLong(MediaFormat.KEY_DURATION) / 1_000_000f
        } else 0f

        extractor.selectTrack(trackIndex)
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcm = ArrayList<Float>()
        val info = MediaCodec.BufferInfo()
        val timeoutUs = 10_000L
        var inputDone = false
        var outputDone = false

        try {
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

                val outIndex = codec.dequeueOutputBuffer(info, timeoutUs)
                when (outIndex) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    else -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)!!
                        if (info.size > 0) {
                            val shortBuffer = outBuffer.asShortBuffer()
                            shortBuffer.limit(info.size / 2)
                            repeat(shortBuffer.limit()) {
                                pcm.add(shortBuffer.get(it) / 32768f)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }

        DecodedAudio(
            clip = PcmClip(pcm.toFloatArray(), sampleRate, channels),
            durationSec = durationSec,
        )
    }

    private fun selectAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("audio/")) return i
        }
        return null
    }
}
