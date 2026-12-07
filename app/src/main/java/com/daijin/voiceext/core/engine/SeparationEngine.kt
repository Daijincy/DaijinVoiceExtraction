package com.daijin.voiceext.core.engine

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import java.io.File

/** 分轨产出列表。 */
data class SplitResult(val stems: List<StemResult>)

/**
 * 推理引擎抽象。
 *
 * 接入 ONNX Runtime Mobile 时实现本接口：
 *  1. prepare：加载权重、SHA256 校验、session 预热（XNNPACK → CPU EP，intra-op 2 线程）
 *  2. split：解码 → 重采样 44.1k → 按模型 segment 切块 → 推理 → 重叠相加 → 写分轨 WAV
 *
 * 当前默认实现为 [PlaceholderEngine]，只走通任务流与文件产出，不做真实分离。
 */
interface SeparationEngine {

    /** 加载并校验模型权重。 */
    suspend fun prepare(model: ModelSpec)

    /** 执行分块推理；onProgress 回传 0~1。产出文件写入 [outputDir]。 */
    suspend fun split(
        job: SeparationJob,
        outputDir: File,
        onProgress: (Float) -> Unit,
    ): SplitResult
}
