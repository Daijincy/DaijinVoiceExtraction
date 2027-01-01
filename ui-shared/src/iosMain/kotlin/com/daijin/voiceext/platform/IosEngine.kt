package com.daijin.voiceext.platform

import com.daijin.voiceext.core.engine.EngineConfig
import com.daijin.voiceext.core.engine.SeparationEngine
import com.daijin.voiceext.core.engine.SplitResult
import kotlin.concurrent.Volatile
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.model.StemResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext



// ── Kotlin ↔ Swift 桥（Swift 侧实现 DaijinIosNativeEngine 并注册到 DaijinIosNative.engine）──────────

/** Core ML 分离请求：输入是沙盒内的音频文件路径，modelDirPath 是 .mlpackage 目录。 */
class DaijinMdxRequest(
    val inputPath: String,
    val modelDirPath: String,
    val outputDir: String,
    val jobId: String,
    val trimStartSec: Float,
    val trimEndSec: Float,
    val threads: Int,
    /** Core ML 计算单元：all / cpuAndNeuralEngine / cpuOnly */
    val computeUnits: String = "all",
)

/** 推理进度回调（Swift 从后台线程调用）。progress ∈ 0..1。 */
interface DaijinMdxListener {
    fun onProgress(progress: Float, stage: String)
}

/** 分离结果：成功时给两条分轨的绝对路径（16-bit PCM WAV），失败时 error 为可展示原因。 */
class DaijinMdxOutcome(
    val ok: Boolean,
    val vocalsPath: String,
    val instrumentalPath: String,
    val error: String,
)

class DaijinProbeOutcome(
    val ok: Boolean,
    val message: String,
    val inputShape: String,
    val outputShape: String,
    val elapsedMs: Long,
)

/** Swift 侧实现：内部用 aduoer-uvr 的 SourceSeparator（Core ML）做 MDX 推理并套用 1.021 补偿。 */
interface DaijinIosNativeEngine {
    fun separateMdx(request: DaijinMdxRequest, listener: DaijinMdxListener): DaijinMdxOutcome
    /** 取消指定任务：取消 Swift Task（SourceSeparator 在分块边界 checkCancellation 抛错），并尽快唤醒阻塞调用。 */
    fun cancel(jobId: String)
    fun probeModel(modelPath: String, modelId: String): DaijinProbeOutcome
    fun audioDuration(path: String): Double
    /** 清掉编译产物缓存（移除/重新下载模型时调用）。 */
    fun clearCompiledModels()
    /** 波形峰值：返回逗号分隔的 0..1 浮点串（按 bucket 取绝对值峰值），失败返回空串。 */
    fun waveformPeaks(path: String, buckets: Int): String
    /** 分轨转码为 M4A（AAC 256k），成功返回 true。 */
    fun transcodeToM4A(sourcePath: String, destPath: String): Boolean
}

/** Swift 侧「完成后自动导出到文件夹」桥：系统文件夹选择 + security-scoped bookmark 持久化。 */
interface DaijinIosAutoExportBridge {
    fun pickFolder(): Boolean
    fun hasFolder(): Boolean
    fun folderName(): String
    fun clearFolder()
    fun exportFiles(paths: List<String>, names: List<String>): Boolean
}

/** Swift 侧触感桥（UIImpactFeedbackGenerator / UINotificationFeedbackGenerator）。 */
interface DaijinIosHaptics {
    fun impact(kind: String)
    fun notify(kind: String)
    fun selection()
}

/** 下载进度监听（Swift URLSession 回调）。 */
interface DaijinDownloadListener {
    fun onProgress(bytes: Long, total: Long)
}

/** Swift 侧流式下载桥：阻塞直到下载结束；返回空串表示成功，否则为错误文案。 */
interface DaijinIosDownloader {
    fun download(url: String, destPath: String, listener: DaijinDownloadListener): String
    fun cancel()
}

/** Swift 侧后台保活 / 实时活动桥（ActivityKit 实时活动 + 灵动岛 + 后台音频 + 完成本地通知）。 */
interface DaijinIosKeepAliveBridge {
    fun isAvailable(): Boolean
    fun start(title: String, detail: String, liveActivity: Boolean, keepAudio: Boolean)
    fun update(progress: Float, stage: String, etaSec: Float)
    fun end(done: Boolean, message: String)
}

/** Swift 在 @main init 里注入：`DaijinIosNative.shared.engine = DaijinEngineBridge()` 等。 */
object DaijinIosNative {
    var engine: DaijinIosNativeEngine? = null
    var haptics: DaijinIosHaptics? = null
    var downloader: DaijinIosDownloader? = null
    var keepAlive: DaijinIosKeepAliveBridge? = null
    var autoExport: DaijinIosAutoExportBridge? = null
}

// ── SeparationEngine 的 iOS 实现（Core ML 原生推理，仅 MDX 两轨）────────────────────────────────

class IosMdxEngine(
    private val modelDir: String,
    private val config: EngineConfig,
) : SeparationEngine {

    @Volatile
    private var activeJobId: String? = null

    override suspend fun prepare(model: ModelSpec) {
        check(PlatformFs.exists(modelDir)) { "模型权重不存在，请先在模型库下载" }
        check(DaijinIosNative.engine != null) { "iOS 推理桥未注册（Swift 侧未注入 DaijinEngineBridge）" }
    }

    override fun cancel() {
        val id = activeJobId ?: return
        runCatching { DaijinIosNative.engine?.cancel(id) }
    }

    override suspend fun split(
        job: SeparationJob,
        outputDir: String,
        onProgress: (progress: Float, stage: String) -> Unit,
        onStats: (chunkDone: Int, chunkTotal: Int, etaSec: Float) -> Unit,
    ): SplitResult = withContext(Dispatchers.Default) {
        val engine = DaijinIosNative.engine ?: error("iOS 推理桥未注册")
        activeJobId = job.id
        onProgress(0.02f, "准备音频")
        PlatformFs.mkdirs(outputDir)
        val request = DaijinMdxRequest(
            inputPath = job.audio.path,
            modelDirPath = modelDir,
            outputDir = outputDir,
            jobId = job.id,
            trimStartSec = job.audio.trimStartSec,
            trimEndSec = job.audio.trimEndSec,
            threads = config.threads,
            computeUnits = config.computeUnits,
        )
        val startedAt = PlatformClock.elapsedRealtimeMs()
        val outcome = engine.separateMdx(
            request,
            object : DaijinMdxListener {
                override fun onProgress(progress: Float, stage: String) {
                    val p = progress.coerceIn(0f, 1f)
                    val mapped = 0.05f + 0.92f * p
                    onProgress(mapped, stage.ifBlank { "Core ML 推理" })
                    // ETA 估算：按已耗时与进度比例外推；chunkTotal 传 0 表示「连续进度模式」
                    val elapsed = (PlatformClock.elapsedRealtimeMs() - startedAt) / 1000f
                    if (p > 0.02f && elapsed > 0.5f) {
                        val eta = (elapsed * (1f - p) / p).coerceAtLeast(0f)
                        onStats(0, 0, eta)
                    }
                }
            },
        )
        // bridge.cancel() 后 Swift 侧抛 CancellationError 并快速返回；这里把协程取消状态抛出，避免误装成 FAILED
        currentCoroutineContext().ensureActive()
        if (!outcome.ok) {
            val msg = outcome.error.ifBlank { "Core ML 分离失败" }
            if (msg.contains("取消") || msg.contains("cancel", ignoreCase = true)) {
                throw kotlinx.coroutines.CancellationException("已取消")
            }
            error(msg)
        }
        onProgress(0.98f, "写出分轨")
        val stems = buildList {
            if (outcome.vocalsPath.isNotEmpty()) {
                add(StemResult(StemKeys.VOCALS, "人声", outcome.vocalsPath))
            }
            if (outcome.instrumentalPath.isNotEmpty()) {
                add(StemResult(StemKeys.INSTRUMENTAL, "伴奏", outcome.instrumentalPath))
            }
        }
        check(stems.isNotEmpty()) { "Core ML 未返回分轨文件" }
        onProgress(1f, "完成")
        SplitResult(stems)
    }

    override fun close() {
        activeJobId = null
    }
}

actual fun createSeparationEngine(
    model: ModelSpec,
    modelFile: String,
    config: EngineConfig,
): SeparationEngine {
    check(model.coreMl != null) { "该模型在 iOS 版暂不支持（当前仅 Core ML 版 UVR-MDX-NET Inst HQ 3）" }
    return IosMdxEngine(modelFile, config)
}

actual suspend fun runModelProbe(model: ModelSpec, modelFile: String): ModelProbeResult =
    withContext(Dispatchers.Default) {
        if (!PlatformFs.exists(modelFile)) {
            return@withContext ModelProbeResult(false, "权重文件不存在")
        }
        val engine = DaijinIosNative.engine
            ?: return@withContext ModelProbeResult(false, "iOS 推理桥未注册")
        val t0 = PlatformClock.nowMillis()
        val outcome = runCatching { engine.probeModel(modelFile, model.id) }.getOrNull()
            ?: return@withContext ModelProbeResult(false, "Core ML 模型加载失败")
        ModelProbeResult(
            ok = outcome.ok,
            message = outcome.message,
            inputShape = outcome.inputShape,
            outputShape = outcome.outputShape,
            elapsedMs = if (outcome.elapsedMs > 0) outcome.elapsedMs else PlatformClock.nowMillis() - t0,
        )
    }
