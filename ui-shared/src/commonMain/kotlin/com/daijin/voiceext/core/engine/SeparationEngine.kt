package com.daijin.voiceext.core.engine

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import com.daijin.voiceext.platform.cpuCount

/** 分轨产出列表。 */
data class SplitResult(val stems: List<StemResult>)

/** 引擎运行配置（来自设置页）。 */
data class EngineConfig(
    /** 推理线程数；0 = 自动（按 CPU 规模取 2~4）。 */
    val threads: Int = 0,
    /** 块间重叠率 0~1 */
    val overlap: Float = 0.125f,
    /** iOS Core ML 计算单元：all / cpuAndNeuralEngine / cpuOnly（Android 忽略） */
    val computeUnits: String = "all",
)

/**
 * 推理引擎抽象（ONNX Runtime Mobile）。
 * prepare 加载权重并预热；split 分块推理，进度回调带阶段文案；close 释放 session。
 * [onStats] 回报（已完成块, 总块, 预计剩余秒），供 UI 显示 ETA 与连续进度。
 */
interface SeparationEngine : AutoCloseable {

    suspend fun prepare(model: ModelSpec)

    suspend fun split(
        job: SeparationJob,
        outputDir: String,
        onProgress: (progress: Float, stage: String) -> Unit,
        onStats: (chunkDone: Int, chunkTotal: Int, etaSec: Float) -> Unit = { _, _, _ -> },
    ): SplitResult

    override fun close()

    /** 请求中止正在进行的推理（可在任意线程调用；Android 默认不支持，iOS 会取消 Swift 推理 Task）。 */
    fun cancel() {}

    companion object {
        /** 自动线程数：逻辑核的一半，夹在 2~4（避免小核拖慢 XNNPACK）。 */
        fun autoThreads(): Int =
            (cpuCount() / 2).coerceIn(2, 4)
    }
}