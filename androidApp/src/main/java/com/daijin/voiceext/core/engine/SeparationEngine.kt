package com.daijin.voiceext.core.engine

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import java.io.File

/** 分轨产出列表。 */
data class SplitResult(val stems: List<StemResult>)

/** 引擎运行配置（来自设置页）。 */
data class EngineConfig(
    val threads: Int = 2,
    /** 块间重叠率 0~1 */
    val overlap: Float = 0.25f,
)

/**
 * 推理引擎抽象（ONNX Runtime Mobile）。
 * prepare 加载权重并预热；split 分块推理，进度回调带阶段文案；close 释放 session。
 */
interface SeparationEngine : AutoCloseable {

    suspend fun prepare(model: ModelSpec)

    suspend fun split(
        job: SeparationJob,
        outputDir: File,
        onProgress: (progress: Float, stage: String) -> Unit,
    ): SplitResult

    override fun close()
}