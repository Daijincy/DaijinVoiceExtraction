package com.daijin.voiceext.core.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.daijin.voiceext.platform.AndroidAudioDecoder
import com.daijin.voiceext.platform.PlatformPaths
import com.daijin.voiceext.core.audio.DiskOverlapAdder
import com.daijin.voiceext.core.audio.OverlapAdder
import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.trimRange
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
 *  - [1,S,2,n]：多轨；htdemucs-6s 源序 [drums,bass,other,vocals,guitar,piano]，
 *    guitar/piano 在累加阶段直接并入 other（共享同一累加器，省内存）。
 *
 * v0.3 闪退修复：累加器改磁盘 mmap（off-heap），逐轨 finish→写盘→释放，
 * 堆峰值与轨数/时长解耦。
 */
class WaveformEngine(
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
        outputDir: String,
        onProgress: (Float, String) -> Unit,
        onStats: (Int, Int, Float) -> Unit,
    ): SplitResult = withContext(Dispatchers.Default) {
        val sess = session ?: error("引擎未 prepare")
        onProgress(0.02f, "解码音频")
        val decoded = AndroidAudioDecoder().decode(job.audio.path)
        onProgress(0.06f, "重采样 44.1kHz")
        val clip = Resampler.toStereo(Resampler.resample(decoded.clip.trimRange(job.audio.trimStartSec, job.audio.trimEndSec), SR))
        val totalFrames = clip.samples.size / 2
        check(totalFrames > 0) { "音频为空" }

        val chunk = (spec.segmentSec * SR).toInt()
        val overlapFrames = (chunk * config.overlap).toInt().coerceIn(1024, chunk / 2)
        val step = chunk - overlapFrames
        val window = OverlapAdder.hannWindow(chunk)
        val perStem = 2 * chunk

        val olaDir = File(PlatformPaths.cacheDir(), "ola/${job.id}")
        var order: List<String> = emptyList()
        var adders: Map<String, DiskOverlapAdder> = emptyMap()

        try {
            val env = OrtEnvironment.getEnvironment()
            val inputName = sess.inputNames.first()
            val input = FloatArray(perStem)
            val shape = longArrayOf(1, 2, chunk.toLong())

            val starts = mutableListOf<Int>()
            var s0 = 0
            while (s0 < totalFrames) {
                starts += s0
                s0 += step
            }

            var emaMs = 0.0
            starts.forEachIndexed { idx, start ->
                currentCoroutineContext().ensureActive()
                val chunkT0 = System.nanoTime()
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

                if (adders.isEmpty()) {
                    order = resolveStemKeys(outShape)
                    adders = order.distinct().associateWith { key ->
                        DiskOverlapAdder(totalFrames, 2, SR, olaDir, key)
                    }
                }
                check(outFlat.size >= order.size * perStem) {
                    "模型输出尺寸异常：${outFlat.size}（布局 ${outShape.joinToString("x")}）"
                }
                val chunkData = FloatArray(perStem)
                order.forEachIndexed { si, key ->
                    for (f in 0 until chunk) {
                        chunkData[2 * f] = outFlat[si * perStem + f]
                        chunkData[2 * f + 1] = outFlat[si * perStem + chunk + f]
                    }
                    adders.getValue(key).addChunk(start, chunkData, window)
                }
                val p = 0.08f + 0.80f * (idx + 1f) / starts.size
                onProgress(p, "分离推理 ${idx + 1}/${starts.size} 块")
                val ms = (System.nanoTime() - chunkT0) / 1e6
                emaMs = if (emaMs == 0.0) ms else emaMs * 0.7 + ms * 0.3
                onStats(idx + 1, starts.size, (emaMs * (starts.size - idx - 1) / 1000.0 + 1.5).toFloat())
            }

            onProgress(0.90f, "逐轨合成写盘")
            val outDir = File(outputDir).apply { mkdirs() }
            val labels = mapOf(
                StemKeys.VOCALS to "人声",
                StemKeys.INSTRUMENTAL to "伴奏",
                StemKeys.DRUMS to "鼓",
                StemKeys.BASS to "贝斯",
                StemKeys.OTHER to "其他",
            )
            val results = mutableListOf<StemResult>()
            val writeOrder = listOf(
                StemKeys.VOCALS, StemKeys.INSTRUMENTAL,
                StemKeys.DRUMS, StemKeys.BASS, StemKeys.OTHER,
            ).filter { adders.containsKey(it) }

            writeOrder.forEachIndexed { i, key ->
                currentCoroutineContext().ensureActive()
                val pcm = adders.getValue(key).finish()
                val file = File(outDir, "${job.id}_$key.wav")
                WavWriter.write(file.absolutePath, pcm)
                results += StemResult(key, labels.getValue(key), file.absolutePath)
                onProgress(0.90f + 0.09f * (i + 1) / writeOrder.size, "写出「${labels.getValue(key)}」")
            }

            // 单轨模型补伴奏 = 混音 − 人声（流式逐段，避免双份全曲堆驻留）
            if (results.any { it.key == StemKeys.VOCALS } &&
                results.none { it.key == StemKeys.INSTRUMENTAL }
            ) {
                val vocFile = File(results.first { it.key == StemKeys.VOCALS }.filePath)
                val inst = subtractFromMix(clip, vocFile)
                val file = File(outDir, "${job.id}_${StemKeys.INSTRUMENTAL}.wav")
                WavWriter.write(file.absolutePath, inst)
                results += StemResult(StemKeys.INSTRUMENTAL, "伴奏", file.absolutePath)
            }
            onProgress(1f, "完成")
            SplitResult(results.sortedBy { r -> writeOrder.indexOf(r.key).let { if (it < 0) 99 else it } })
        } finally {
            adders.values.forEach { it.close() }
            olaDir.deleteRecursively()
        }
    }

    /** 从已写出的人声 WAV 读回并做 混音−人声（跳过头 44 字节，流式）。 */
    private fun subtractFromMix(mix: PcmClip, vocalsWav: File): PcmClip {
        val out = FloatArray(mix.samples.size)
        vocalsWav.inputStream().use { input ->
            var skipped = 0L
            while (skipped < 44) {
                val s = input.skip(44 - skipped)
                if (s <= 0) break
                skipped += s
            }
            val buf = ByteArray(64 * 1024)
            var idx = 0
            var carry = -1 // 上一轮落单的低字节
            while (idx < out.size) {
                val n = input.read(buf)
                if (n < 0) break
                var b = 0
                if (carry >= 0 && n > 0) {
                    val s = (carry or (buf[0].toInt() shl 8)).toShort()
                    out[idx++] = mix.samples[idx - 1] - s / 32768f
                    b = 1
                }
                carry = -1
                while (b + 1 < n && idx < out.size) {
                    val s = ((buf[b].toInt() and 0xFF) or (buf[b + 1].toInt() shl 8)).toShort()
                    out[idx] = mix.samples[idx] - s / 32768f
                    idx++
                    b += 2
                }
                if (b < n) carry = buf[b].toInt() and 0xFF
            }
            while (idx < out.size) {
                out[idx] = mix.samples[idx]
                idx++
            }
        }
        return PcmClip(out, SR, 2)
    }

    /** 依据输出形状决定轨序；guitar/piano 与 other 共享累加器。 */
    private fun resolveStemKeys(shape: LongArray): List<String> {
        if (shape.size == 3) return listOf(StemKeys.VOCALS)
        return when (shape[1].toInt()) {
            6 -> listOf(
                StemKeys.DRUMS, StemKeys.BASS, StemKeys.OTHER,
                StemKeys.VOCALS, StemKeys.OTHER, StemKeys.OTHER,
            )
            4 -> listOf(StemKeys.DRUMS, StemKeys.BASS, StemKeys.OTHER, StemKeys.VOCALS)
            2 -> listOf(StemKeys.VOCALS, StemKeys.INSTRUMENTAL)
            else -> listOf(StemKeys.VOCALS)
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