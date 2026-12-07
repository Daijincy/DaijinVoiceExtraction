package com.daijin.voiceext.core.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.daijin.voiceext.core.audio.AudioDecoder
import com.daijin.voiceext.core.audio.OverlapAdder
import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.WavWriter
import com.daijin.voiceext.core.dsp.Resampler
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
 * 波形域通用引擎（Mini-BS-RoFormer 4s / htdemucs-6s 的 ONNX 导出）。
 *
 * 输入 [1,2,chunkSamples]（声道平面）；输出兼容：
 *  - [1,2,n]：单轨（视为人声），伴奏 = 混音 − 人声
 *  - [1,S,2,n]：多轨（每轨内声道平面）；htdemucs-6s 官方源序
 *    [drums,bass,other,vocals,guitar,piano]，guitar/piano 并入 other。
 * Hann 窗重叠相加消接缝。
 */
class WaveformEngine(
    private val context: Context,
    private val modelFile: File,
    private val spec: ModelSpec,
    private val config: EngineConfig,
) : SeparationEngine {

    private var session: OrtSession? = null

    override suspend fun prepare(model: ModelSpec): Unit = withContext(Dispatchers.IO) {
        check(modelFile.exists()) { "模型文件不存在，请先在模型库导入 ONNX" }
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
        val clip = Resampler.toStereo(Resampler.resample(decoded.clip, SR))
        val totalFrames = clip.samples.size / 2
        check(totalFrames > 0) { "音频为空" }

        val chunk = (spec.segmentSec * SR).toInt()
        val overlapFrames = (chunk * config.overlap).toInt().coerceIn(1024, chunk / 2)
        val step = chunk - overlapFrames
        val window = OverlapAdder.hannWindow(chunk)

        var stemOrder: List<Pair<String, String>>? = null
        var adders: Map<String, OverlapAdder> = emptyMap()

        val env = OrtEnvironment.getEnvironment()
        val inputName = sess.inputNames.first()
        val input = FloatArray(2 * chunk)
        val shape = longArrayOf(1, 2, chunk.toLong())
        val perStem = 2 * chunk

        val starts = mutableListOf<Int>()
        var s0 = 0
        while (s0 < totalFrames) {
            starts += s0
            s0 += step
        }

        starts.forEachIndexed { idx, start ->
            currentCoroutineContext().ensureActive()
            java.util.Arrays.fill(input, 0f)
            val frames = minOf(chunk, totalFrames - start)
            for (f in 0 until frames) {
                input[f] = clip.samples[(start + f) * 2]
                input[chunk + f] = clip.samples[(start + f) * 2 + 1]
            }
            val (outShape, outFlat) = OnnxTensor.createTensor(
                env, FloatBuffer.wrap(input), shape,
            ).use { tensor ->
                sess.run(mapOf(inputName to tensor)).use { result ->
                    val outTensor = result.get(0) as OnnxTensor
                    val outDims = outTensor.info.shape
                    val buf = outTensor.floatBuffer
                    val arr = FloatArray(buf.remaining())
                    buf.get(arr)
                    Pair(outDims, arr)
                }
            }

            if (stemOrder == null) {
                stemOrder = resolveStems(outShape)
                adders = stemOrder!!.associate { (key, _) ->
                    key to OverlapAdder(totalFrames, 2, SR)
                }
            }
            val order = stemOrder!!
            check(outFlat.size >= order.size * perStem) {
                "模型输出尺寸异常：${outFlat.size}（布局 ${outShape.joinToString("x")}）"
            }
            order.forEachIndexed { si, (key, _) ->
                // 输出统一为声道平面 [2,n]，转交错后重叠相加
                val chunkData = FloatArray(perStem)
                for (f in 0 until chunk) {
                    chunkData[2 * f] = outFlat[si * perStem + f]
                    chunkData[2 * f + 1] = outFlat[si * perStem + chunk + f]
                }
                adders.getValue(key).addChunk(start, chunkData, window)
            }
            val p = 0.08f + 0.82f * (idx + 1f) / starts.size
            onProgress(p, "分离推理 ${idx + 1}/${starts.size} 块")
        }

        onProgress(0.92f, "合成分轨")
        val finished = adders.mapValues { (_, adder) -> adder.finish() }
        val stemsToWrite = LinkedHashMap<String, PcmClip>()
        finished.forEach { (key, pcm) ->
            if (!key.startsWith("__")) stemsToWrite[key] = pcm
        }

        // htdemucs-6s：guitar/piano 并入 other
        val guitar = finished["__guitar__"]
        val piano = finished["__piano__"]
        val other = stemsToWrite[StemKeys.OTHER]
        if (other != null && (guitar != null || piano != null)) {
            val merged = other.samples.copyOf()
            guitar?.samples?.let { g -> for (i in merged.indices) merged[i] += g[i] }
            piano?.samples?.let { p -> for (i in merged.indices) merged[i] += p[i] }
            stemsToWrite[StemKeys.OTHER] = PcmClip(merged, SR, 2)
        }

        // 单轨模型补伴奏 = 混音 − 人声
        val vocals = stemsToWrite[StemKeys.VOCALS]
        if (vocals != null && !stemsToWrite.containsKey(StemKeys.INSTRUMENTAL)) {
            val inst = FloatArray(clip.samples.size) { i ->
                clip.samples[i] - vocals.samples.getOrElse(i) { 0f }
            }
            stemsToWrite[StemKeys.INSTRUMENTAL] = PcmClip(inst, SR, 2)
        }

        onProgress(0.96f, "写出分轨")
        outputDir.mkdirs()
        val labels = mapOf(
            StemKeys.VOCALS to "人声",
            StemKeys.INSTRUMENTAL to "伴奏",
            StemKeys.DRUMS to "鼓",
            StemKeys.BASS to "贝斯",
            StemKeys.OTHER to "其他",
        )
        val results = mutableListOf<StemResult>()
        listOf(
            StemKeys.VOCALS, StemKeys.INSTRUMENTAL,
            StemKeys.DRUMS, StemKeys.BASS, StemKeys.OTHER,
        ).forEach { key ->
            val pcm = stemsToWrite[key] ?: return@forEach
            val file = File(outputDir, "${job.id}_$key.wav")
            WavWriter.write(file, pcm)
            results += StemResult(key, labels.getValue(key), file.absolutePath)
        }
        onProgress(1f, "完成")
        SplitResult(results)
    }

    /** 依据输出形状与模型 id 决定轨序。 */
    private fun resolveStems(shape: LongArray): List<Pair<String, String>> {
        if (shape.size == 3) {
            return listOf(StemKeys.VOCALS to "人声")
        }
        return when (shape[1].toInt()) {
            6 -> listOf(
                StemKeys.DRUMS to "鼓",
                StemKeys.BASS to "贝斯",
                StemKeys.OTHER to "其他",
                StemKeys.VOCALS to "人声",
                "__guitar__" to "吉他",
                "__piano__" to "钢琴",
            )
            4 -> listOf(
                StemKeys.DRUMS to "鼓",
                StemKeys.BASS to "贝斯",
                StemKeys.OTHER to "其他",
                StemKeys.VOCALS to "人声",
            )
            2 -> listOf(
                StemKeys.VOCALS to "人声",
                StemKeys.INSTRUMENTAL to "伴奏",
            )
            else -> listOf(StemKeys.VOCALS to "人声")
        }
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
    }

    companion object {
        const val SR = 44100
    }
}