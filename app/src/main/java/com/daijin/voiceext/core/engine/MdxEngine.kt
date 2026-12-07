package com.daijin.voiceext.core.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.daijin.voiceext.core.audio.AudioDecoder
import com.daijin.voiceext.core.audio.PcmClip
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
 * 管线：解码 → 44.1k 立体声 → STFT(6144/1024) → 按 256 帧分块
 * → ONNX 推理(输入/输出 [1,4,3072,256]，通道序 L.re/L.im/R.re/R.im)
 * → 频谱域重叠融合 → iSTFT 得伴奏 → 人声 = 混音 − 伴奏。
 *
 * 张量布局与 compensate 依据 UVR mdxnet 导出约定；真机听感如有异常
 * 优先核对通道序与 compensate。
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
        val clip = Resampler.toStereo(Resampler.resample(decoded.clip, SAMPLE_RATE))
        val len = clip.samples.size / 2
        check(len > 0) { "音频为空" }
        val left = FloatArray(len) { clip.samples[2 * it] }
        val right = FloatArray(len) { clip.samples[2 * it + 1] }

        onProgress(0.10f, "频谱分析")
        val stft = Stft(N_FFT, HOP)
        val specL = stft.analyze(left)
        val specR = stft.analyze(right)
        val t = specL.frames

        // 伴奏频谱累加器（模型只覆盖前 DIM_F 个 bin）
        val instReL = Array(DIM_F) { FloatArray(t) }
        val instImL = Array(DIM_F) { FloatArray(t) }
        val instReR = Array(DIM_F) { FloatArray(t) }
        val instImR = Array(DIM_F) { FloatArray(t) }
        val weight = FloatArray(t)

        val overlapFrames = (DIM_T * config.overlap).toInt().coerceIn(8, DIM_T / 2)
        val step = DIM_T - overlapFrames
        val starts = mutableListOf<Int>()
        var s = 0
        while (s < t) {
            starts += s
            s += step
        }

        val env = OrtEnvironment.getEnvironment()
        val inputName = sess.inputNames.first()
        val input = FloatArray(4 * DIM_F * DIM_T)
        val shape = longArrayOf(1, 4, DIM_F.toLong(), DIM_T.toLong())

        starts.forEachIndexed { idx, start ->
            currentCoroutineContext().ensureActive()
            val frames = minOf(DIM_T, t - start)
            java.util.Arrays.fill(input, 0f)
            for (f in 0 until frames) {
                for (b in 0 until DIM_F) {
                    val col = f
                    val base = b * DIM_T + col
                    input[base] = specL.re[b][start + f]
                    input[DIM_F * DIM_T + base] = specL.im[b][start + f]
                    input[2 * DIM_F * DIM_T + base] = specR.re[b][start + f]
                    input[3 * DIM_F * DIM_T + base] = specR.im[b][start + f]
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

            // 边界斜坡权重融合（重叠区线性交叉淡化）
            for (f in 0 until frames) {
                val w = rampWeight(f, frames, overlapFrames)
                val dst = start + f
                weight[dst] += w
                for (b in 0 until DIM_F) {
                    val base = b * DIM_T + f
                    instReL[b][dst] += outFlat[base] * COMPENSATE * w
                    instImL[b][dst] += outFlat[DIM_F * DIM_T + base] * COMPENSATE * w
                    instReR[b][dst] += outFlat[2 * DIM_F * DIM_T + base] * COMPENSATE * w
                    instImR[b][dst] += outFlat[3 * DIM_F * DIM_T + base] * COMPENSATE * w
                }
            }
            val p = 0.12f + 0.76f * (idx + 1f) / starts.size
            onProgress(p, "分离推理 ${idx + 1}/${starts.size} 块")
        }

        for (f in 0 until t) {
            val w = if (weight[f] < 1e-6f) 1f else weight[f]
            for (b in 0 until DIM_F) {
                instReL[b][f] /= w
                instImL[b][f] /= w
                instReR[b][f] /= w
                instImR[b][f] /= w
            }
        }

        onProgress(0.90f, "逆变换合成")
        val instL = stft.synthesize(Spectrogram(instReL, instImL, t, DIM_F), len)
        val instR = stft.synthesize(Spectrogram(instReR, instImR, t, DIM_F), len)
        val vocL = FloatArray(len) { left[it] - instL[it] }
        val vocR = FloatArray(len) { right[it] - instR[it] }

        onProgress(0.95f, "写出分轨")
        outputDir.mkdirs()
        val vocalsFile = File(outputDir, "${job.id}_${StemKeys.VOCALS}.wav")
        val instFile = File(outputDir, "${job.id}_${StemKeys.INSTRUMENTAL}.wav")
        WavWriter.write(vocalsFile, interleave(vocL, vocR))
        WavWriter.write(instFile, interleave(instL, instR))
        onProgress(1f, "完成")
        SplitResult(
            listOf(
                StemResult(StemKeys.VOCALS, "人声", vocalsFile.absolutePath),
                StemResult(StemKeys.INSTRUMENTAL, "伴奏", instFile.absolutePath),
            ),
        )
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
    }

    private fun interleave(l: FloatArray, r: FloatArray): PcmClip {
        val out = FloatArray(l.size * 2)
        for (i in l.indices) {
            out[2 * i] = l[i]
            out[2 * i + 1] = r[i]
        }
        return PcmClip(out, SAMPLE_RATE, 2)
    }

    companion object {
        const val SAMPLE_RATE = 44100
        const val N_FFT = 6144
        const val HOP = 1024
        const val DIM_F = 3072
        const val DIM_T = 256
        const val COMPENSATE = 1.021f

        fun rampWeight(f: Int, frames: Int, border: Int): Float {
            val edge = minOf(f, frames - 1 - f)
            return (edge.toFloat() / border).coerceIn(0.05f, 1f)
        }
    }
}