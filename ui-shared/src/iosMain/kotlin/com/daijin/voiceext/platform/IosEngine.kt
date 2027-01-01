package com.daijin.voiceext.platform

import com.daijin.voiceext.core.engine.EngineConfig
import com.daijin.voiceext.core.engine.SeparationEngine
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.model.StemResult
import kotlinx.coroutines.Dispatchers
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
    fun probeModel(modelPath: String, modelId: String): DaijinProbeOutcome
    fun audioDuration(path: String): Double
}

/** Swift 在 @main init 里注入：`DaijinIosNative.shared.engine = DaijinEngineBridge()`。 */
object DaijinIosNative {
    var engine: DaijinIosNativeEngine? = null
}

// ── SeparationEngine 的 iOS 实现（Core ML 原生推理，仅 MDX 两轨）────────────────────────────────

class IosMdxEngine(
    private val modelDir: String,
    private val config: EngineConfig,
) : SeparationEngine {

    override suspend fun prepare(model: ModelSpec) {
        check(PlatformFs.exists(modelDir)) { "模型权重不存在，请先在模型库下载" }
        check(DaijinIosNative.engine != null) { "iOS 推理桥未注册（Swift 侧未注入 DaijinEngineBridge）" }
    }

    override suspend fun split(
        job: SeparationJob,
        outputDir: String,
        onProgress: (progress: Float, stage: String) -> Unit,
        onStats: (chunkDone: Int, chunkTotal: Int, etaSec: Float) -> Unit,
    ): SplitResult = withContext(Dispatchers.Default) {
        val engine = DaijinIosNative.engine ?: error("iOS 推理桥未注册")
        onProgress(0.02f, "解码音频")
        PlatformFs.mkdirs(outputDir)
        val request = DaijinMdxRequest(
            inputPath = job.audio.path,
            modelDirPath = modelDir,
            outputDir = outputDir,
            jobId = job.id,
            trimStartSec = job.audio.trimStartSec,
            trimEndSec = job.audio.trimEndSec,
            threads = config.threads,
        )
        val outcome = engine.separateMdx(
            request,
            object : DaijinMdxListener {
                override fun onProgress(progress: Float, stage: String) {
                    val mapped = 0.05f + 0.92f * progress.coerceIn(0f, 1f)
                    onProgress(mapped, stage.ifBlank { "Core ML 推理" })
                }
            },
        )
        if (!outcome.ok) error(outcome.error.ifBlank { "Core ML 分离失败" })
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

    override fun close() {}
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
