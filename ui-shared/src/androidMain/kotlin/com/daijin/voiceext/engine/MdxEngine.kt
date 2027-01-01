package com.daijin.voiceext.core.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.daijin.voiceext.platform.AndroidAudioDecoder
import com.daijin.voiceext.platform.PlatformPaths
import com.daijin.voiceext.core.audio.DiskOverlapAdder
import com.daijin.voiceext.core.audio.OverlapAdder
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * MDX-NET 频域引擎（UVR-MDX-NET Inst HQ 3）。
 *
 * v0.3 闪退修复：逐块局部 STFT + Hann 窗磁盘 mmap 重叠相加，
 * 峰值堆内存与歌曲长度基本无关。
 *
 * v0.8 性能重写（目标 2×）：
 *  1. 两级流水线：主协程做 STFT 备料，独立推理线程做 ONNX + iSTFT + OLA，
 *     备料耗时被推理完全掩盖（ArrayBlockingQueue 背压，3 个帧对象轮转）。
 *  2. 零拷贝：输入用直接 FloatBuffer 复用（ORT 直接包裹，不复制），
 *     输出读回复用数组，频谱/缓冲全部预分配，逐块零 GC。
 *  3. 线程自适应 + 紧凑重叠（见设置页），配合 XNNPACK EP。
 *
 * 张量布局 [1,4,3072,256]：L.re / L.im / R.re / R.im；
 * 输出为伴奏频谱，compensate=1.021（UVR 导出约定）。
 */
class MdxEngine(
    private val modelFile: File,
    private val config: EngineConfig,
) : SeparationEngine {

    private var session: OrtSession? = null

    override suspend fun prepare(model: ModelSpec): Unit = withContext(Dispatchers.IO) {
        check(modelFile.exists()) { "模型文件不存在，请先在模型库下载" }
        session = Ort.createSession(modelFile, config.threads)
    }

    /** 一块的备料结果：直接缓冲输入 + 原始混音段（人声 = 混音 − 伴奏）。 */
    private class Prepared(chunkSamples: Int) {
        val buf: FloatBuffer = ByteBuffer
            .allocateDirect(INPUT_FLOATS * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        val segL = FloatArray(chunkSamples)
        val segR = FloatArray(chunkSamples)
        var start = 0
        var idx = 0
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
        val clip = Resampler.toStereo(Resampler.resample(decoded.clip.trimRange(job.audio.trimStartSec, job.audio.trimEndSec), SAMPLE_RATE))
        val totalFrames = clip.samples.size / 2
        check(totalFrames > 0) { "音频为空" }

        val chunkSamples = DIM_T * HOP
        val overlapSamples = (chunkSamples * config.overlap).toInt().coerceIn(HOP * 8, chunkSamples / 2)
        val step = chunkSamples - overlapSamples
        val window = OverlapAdder.hannWindow(chunkSamples)

        val olaDir = File(PlatformPaths.cacheDir(), "ola/${job.id}")
        val vocAdder = DiskOverlapAdder(totalFrames, 2, SAMPLE_RATE, olaDir, "vocals")
        val instAdder = DiskOverlapAdder(totalFrames, 2, SAMPLE_RATE, olaDir, "inst")

        val starts = mutableListOf<Int>()
        var s0 = 0
        while (s0 < totalFrames) {
            starts += s0
            s0 += step
        }
        val total = starts.size

        // 流水线对象池：3 个帧对象（2 在队列 + 1 在推理线程）
        val free = ArrayBlockingQueue<Prepared>(3)
        repeat(3) { free.put(Prepared(chunkSamples)) }
        val ready = ArrayBlockingQueue<Prepared>(2)
        val prepStft = Stft(N_FFT, HOP)
        val postStft = Stft(N_FFT, HOP)
        // 备料频谱写入这两块复用数组：先写 L 填平面 0/1，再写 R 填 2/3，
        // 避免两次 analyze 落到同一块缓冲而互相覆盖（v0.8.1 修复人声残留伴奏）。
        val prepFrames = chunkSamples / HOP + 1
        val prepRe = Array(DIM_F) { FloatArray(prepFrames) }
        val prepIm = Array(DIM_F) { FloatArray(prepFrames) }
        val env = OrtEnvironment.getEnvironment()
        val inputName = sess.inputNames.first()
        val shape = longArrayOf(1, 4, DIM_F.toLong(), DIM_T.toLong())

        val fail = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        var emaMs = 0.0

        val worker = Thread({
            // 推理 + 合成线程：复用全部输出缓冲，逐块零分配
            val outFlat = FloatArray(INPUT_FLOATS)
            val specReL = Array(DIM_F) { FloatArray(DIM_T) }
            val specImL = Array(DIM_F) { FloatArray(DIM_T) }
            val specReR = Array(DIM_F) { FloatArray(DIM_T) }
            val specImR = Array(DIM_F) { FloatArray(DIM_T) }
            val instChunk = FloatArray(chunkSamples * 2)
            val vocChunk = FloatArray(chunkSamples * 2)
            try {
                while (!stop.get()) {
                    val p = ready.take()
                    if (p.idx < 0) break
                    val t0 = System.nanoTime()
                    p.buf.position(0)
                    OnnxTensor.createTensor(env, p.buf, shape).use { tensor ->
                        sess.run(mapOf(inputName to tensor)).use { result ->
                            val outTensor = result.get(0) as OnnxTensor
                            outTensor.floatBuffer.get(outFlat)
                        }
                    }
                    check(outFlat.size == INPUT_FLOATS) {
                        "模型输出尺寸异常：${outFlat.size}，期望 $INPUT_FLOATS（需 UVR MDX-NET 导出）"
                    }
                    val plane = DIM_F * DIM_T
                    for (b in 0 until DIM_F) {
                        val row = b * DIM_T
                        for (f in 0 until DIM_T) {
                            val base = row + f
                            specReL[b][f] = outFlat[base] * COMPENSATE
                            specImL[b][f] = outFlat[plane + base] * COMPENSATE
                            specReR[b][f] = outFlat[2 * plane + base] * COMPENSATE
                            specImR[b][f] = outFlat[3 * plane + base] * COMPENSATE
                        }
                    }
                    val instL = postStft.synthesize(Spectrogram(specReL, specImL, DIM_T, DIM_F), chunkSamples)
                    val instR = postStft.synthesize(Spectrogram(specReR, specImR, DIM_T, DIM_F), chunkSamples)
                    for (f in 0 until chunkSamples) {
                        instChunk[2 * f] = instL[f]
                        instChunk[2 * f + 1] = instR[f]
                        vocChunk[2 * f] = p.segL[f] - instL[f]
                        vocChunk[2 * f + 1] = p.segR[f] - instR[f]
                    }
                    instAdder.addChunk(p.start, instChunk, window)
                    vocAdder.addChunk(p.start, vocChunk, window)

                    val done = p.idx + 1
                    val ms = (System.nanoTime() - t0) / 1e6
                    emaMs = if (emaMs == 0.0) ms else emaMs * 0.7 + ms * 0.3
                    val etaSec = (emaMs * (total - done) / 1000.0 + 1.5).toFloat()
                    onProgress(0.08f + 0.80f * done / total, "分离推理 $done/$total 块")
                    onStats(done, total, etaSec)
                    free.put(p)
                }
            } catch (t: Throwable) {
                fail.set(t)
            }
        }, "dve-infer").apply { isDaemon = true }

        /** 带失败/取消感知的阻塞 take，避免 worker 异常后主协程死等。 */
        suspend fun takeFree(): Prepared {
            while (true) {
                fail.get()?.let { throw it }
                currentCoroutineContext().ensureActive()
                val p = free.poll(200, TimeUnit.MILLISECONDS)
                if (p != null) return p
            }
        }
        suspend fun putReady(p: Prepared) {
            while (!ready.offer(p, 200, TimeUnit.MILLISECONDS)) {
                fail.get()?.let { throw it }
                currentCoroutineContext().ensureActive()
            }
        }

        try {
            worker.start()
            starts.forEachIndexed { idx, start ->
                currentCoroutineContext().ensureActive()
                fail.get()?.let { throw it }
                val p = takeFree()
                p.start = start
                p.idx = idx
                val frames = minOf(chunkSamples, totalFrames - start)
                java.util.Arrays.fill(p.segL, 0f)
                java.util.Arrays.fill(p.segR, 0f)
                for (f in 0 until frames) {
                    p.segL[f] = clip.samples[(start + f) * 2]
                    p.segR[f] = clip.samples[(start + f) * 2 + 1]
                }
                val plane = DIM_F * DIM_T
                // 左声道：写平面 0（实部）/ 1（虚部）
                prepStft.analyzeInto(p.segL, prepRe, prepIm, prepFrames)
                for (f in 0 until DIM_T) {
                    for (b in 0 until DIM_F) {
                        val base = b * DIM_T + f
                        p.buf.put(base, prepRe[b][f])
                        p.buf.put(plane + base, prepIm[b][f])
                    }
                }
                // 右声道：写平面 2/3（同一块复用数组，此时左声道已进 buf）
                prepStft.analyzeInto(p.segR, prepRe, prepIm, prepFrames)
                for (f in 0 until DIM_T) {
                    for (b in 0 until DIM_F) {
                        val base = b * DIM_T + f
                        p.buf.put(2 * plane + base, prepRe[b][f])
                        p.buf.put(3 * plane + base, prepIm[b][f])
                    }
                }
                putReady(p)
            }
            // 收尾：毒丸停止 worker
            val poison = takeFree()
            poison.idx = -1
            putReady(poison)
            worker.join(60_000)
            fail.get()?.let { throw it }

            onProgress(0.90f, "合成人声轨")
            val outDir = File(outputDir).apply { mkdirs() }
            val vocalsFile = File(outDir, "${job.id}_${StemKeys.VOCALS}.wav")
            WavWriter.write(vocalsFile.absolutePath, vocAdder.finish())
            onProgress(0.95f, "合成伴奏轨")
            val instFile = File(outDir, "${job.id}_${StemKeys.INSTRUMENTAL}.wav")
            WavWriter.write(instFile.absolutePath, instAdder.finish())
            onProgress(1f, "完成")
            SplitResult(
                listOf(
                    StemResult(StemKeys.VOCALS, "人声", vocalsFile.absolutePath),
                    StemResult(StemKeys.INSTRUMENTAL, "伴奏", instFile.absolutePath),
                ),
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            stop.set(true)
            runCatching { free.poll()?.let { it.idx = -1; ready.offer(it, 1, TimeUnit.SECONDS) } }
            worker.join(3_000)
            throw e
        } finally {
            stop.set(true)
            runCatching { free.poll()?.let { it.idx = -1; ready.offer(it, 1, TimeUnit.SECONDS) } }
            runCatching { worker.join(3_000) }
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
        const val INPUT_FLOATS = 4 * DIM_F * DIM_T
    }
}
