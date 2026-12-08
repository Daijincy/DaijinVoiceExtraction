package com.daijin.voiceext.core.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.daijin.voiceext.core.audio.AudioDecoder
import com.daijin.voiceext.core.audio.DiskOverlapAdder
import com.daijin.voiceext.core.audio.OverlapAdder
import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.trimRange
import com.daijin.voiceext.core.audio.WavWriter
import com.daijin.voiceext.core.dsp.Resampler
import com.daijin.voiceext.core.dsp.Spectrogram
import com.daijin.voiceext.core.dsp.Stft
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.model.StemResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer

/**
 * MDX-NET 频域引擎（UVR-MDX-NET Inst HQ 3）。
 *
 * v0.3 闪退修复：不再对全曲做 STFT（4 分钟歌的频谱+累加器 >1GB 堆，
 * 低内存设备必 OOM）。改为**逐块局部 STFT**：
 *   每块取 256 帧音频 → 局部 STFT → ONNX → 局部 iSTFT 得伴奏块
 *   → 人声块 = 混音块 − 伴奏块 → Hann 窗磁盘 mmap 重叠相加。
 * 峰值堆内存与歌曲长度基本无关（≈ 输入 PCM + 单块张量 + 单轨输出）。
 *
 * 张量布局 [1,4,3072,256]：L.re / L.im / R.re / R.im；
 * 输出为伴奏频谱，compensate=1.021（UVR 导出约定）。
 */
class MdxEngine(
    private val context: Context,
    private val modelFile: File,
    private val config: EngineConfig,
) : SeparationEngine {

    private var session: OrtSession? = null

    override suspend fun prepare(model: ModelSpec): Unit = withContext(Dispatchers.IO) {
        check(modelFile.exists()) { "模型文件不存在，请先在模型库下载" }
        session = Ort.createSession(modelFile, config.threads)
    }

    override suspend fun split(
        job: SeparationJob,
        outputDir: File,
        onProgress: (Float, String) -> Unit,
    ): SplitResult = withContext(Dispatchers.Default) {
        val sess = session ?: error("引擎未 prepare")
        onProgress(0.02f, "解码音频")
        val decoded = AudioDecoder(context).decode(job.audio.uri)
        onProgress(0.06f, "重采样 44.1kHz")
        val clip = Resampler.toStereo(Resampler.resample(decoded.clip.trimRange(job.audio.trimStartSec, job.audio.trimEndSec), SAMPLE_RATE))
        val totalFrames = clip.samples.size / 2
        check(totalFrames > 0) { "音频为空" }

        val chunkSamples = DIM_T * HOP
        val overlapSamples = (chunkSamples * config.overlap).toInt().coerceIn(HOP * 8, chunkSamples / 2)
        val step = chunkSamples - overlapSamples
        val window = OverlapAdder.hannWindow(chunkSamples)

        val olaDir = File(context.cacheDir, "ola/${job.id}")
        val vocAdder = DiskOverlapAdder(totalFrames, 2, SAMPLE_RATE, olaDir, "vocals")
        val instAdder = DiskOverlapAdder(totalFrames, 2, SAMPLE_RATE, olaDir, "inst")
        try {
            val stft = Stft(N_FFT, HOP)
            val env = OrtEnvironment.getEnvironment()
            val inputName = sess.inputNames.first()
            val input = FloatArray(4 * DIM_F * DIM_T)
            val shape = longArrayOf(1, 4, DIM_F.toLong(), DIM_T.toLong())
            val segL = FloatArray(chunkSamples)
            val segR = FloatArray(chunkSamples)

            val starts = mutableListOf<Int>()
            var s0 = 0
            while (s0 < totalFrames) {
                starts += s0
                s0 += step
            }

            starts.forEachIndexed { idx, start ->
                currentCoroutineContext().ensureActive()
                val frames = minOf(chunkSamples, totalFrames - start)
                java.util.Arrays.fill(segL, 0f)
                java.util.Arrays.fill(segR, 0f)
                for (f in 0 until frames) {
                    segL[f] = clip.samples[(start + f) * 2]
                    segR[f] = clip.samples[(start + f) * 2 + 1]
                }

                // 局部 STFT：chunkSamples/hop+1 = 257 帧，取前 256 帧
                val specL = stft.analyze(segL)
                val specR = stft.analyze(segR)
                java.util.Arrays.fill(input, 0f)
                for (f in 0 until DIM_T) {
                    for (b in 0 until DIM_F) {
                        val base = b * DIM_T + f
                        input[base] = specL.re[b][f]
                        input[DIM_F * DIM_T + base] = specL.im[b][f]
                        input[2 * DIM_F * DIM_T + base] = specR.re[b][f]
                        input[3 * DIM_F * DIM_T + base] = specR.im[b][f]
                    }
                }

                val outFlat: FloatArray = OnnxTensor.createTensor(
                    env, FloatBuffer.wrap(input), shape,
                ).use { tensor ->
                    sess.run(mapOf(inputName to tensor)).use { result ->
                        val outTensor = result.get(0) as OnnxTensor
                        val buf = outTensor.floatBuffer
                        val arr = FloatArray(buf.remaining())
                        buf.get(arr)
                        arr
                    }
                }
                check(outFlat.size == input.size) {
                    "模型输出尺寸异常：${outFlat.size}，期望 ${input.size}（需 UVR MDX-NET 导出）"
                }

                // 还原伴奏频谱（仅前 DIM_F bin）→ 局部 iSTFT
                val instReL = Array(DIM_F) { b -> FloatArray(DIM_T) { f -> outFlat[b * DIM_T + f] * COMPENSATE } }
                val instImL = Array(DIM_F) { b -> FloatArray(DIM_T) { f -> outFlat[DIM_F * DIM_T + b * DIM_T + f] * COMPENSATE } }
                val instReR = Array(DIM_F) { b -> FloatArray(DIM_T) { f -> outFlat[2 * DIM_F * DIM_T + b * DIM_T + f] * COMPENSATE } }
                val instImR = Array(DIM_F) { b -> FloatArray(DIM_T) { f -> outFlat[3 * DIM_F * DIM_T + b * DIM_T + f] * COMPENSATE } }
                val instL = stft.synthesize(Spectrogram(instReL, instImL, DIM_T, DIM_F), chunkSamples)
                val instR = stft.synthesize(Spectrogram(instReR, instImR, DIM_T, DIM_F), chunkSamples)

                val instChunk = FloatArray(chunkSamples * 2)
                val vocChunk = FloatArray(chunkSamples * 2)
                for (f in 0 until chunkSamples) {
                    instChunk[2 * f] = instL[f]
                    instChunk[2 * f + 1] = instR[f]
                    vocChunk[2 * f] = segL[f] - instL[f]
                    vocChunk[2 * f + 1] = segR[f] - instR[f]
                }
                instAdder.addChunk(start, instChunk, window)
                vocAdder.addChunk(start, vocChunk, window)

                val p = 0.08f + 0.80f * (idx + 1f) / starts.size
                onProgress(p, "分离推理 ${idx + 1}/${starts.size} 块")
            }

            onProgress(0.90f, "合成人声轨")
            outputDir.mkdirs()
            val vocalsFile = File(outputDir, "${job.id}_${StemKeys.VOCALS}.wav")
            WavWriter.write(vocalsFile, vocAdder.finish())
            onProgress(0.95f, "合成伴奏轨")
            val instFile = File(outputDir, "${job.id}_${StemKeys.INSTRUMENTAL}.wav")
            WavWriter.write(instFile, instAdder.finish())
            onProgress(1f, "完成")
            SplitResult(
                listOf(
                    StemResult(StemKeys.VOCALS, "人声", vocalsFile.absolutePath),
                    StemResult(StemKeys.INSTRUMENTAL, "伴奏", instFile.absolutePath),
                ),
            )
        } finally {
            vocAdder.close()
            instAdder.close()
            olaDir.deleteRecursively()
        }
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
    }

    companion object {
        const val SAMPLE_RATE = 44100
        const val N_FFT = 6144
        const val HOP = 1024
        const val DIM_F = 3072
        const val DIM_T = 256
        const val COMPENSATE = 1.021f
    }
}