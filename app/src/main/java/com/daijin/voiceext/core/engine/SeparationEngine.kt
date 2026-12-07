package com.daijin.voiceext.core.engine

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob

/** 分轨输出：轨名 → 临时文件路径 */
data class SplitResult(val stems: Map<String, String>)

/**
 * 推理引擎抽象。
 *
 * TODO(v1): 接入 ONNX Runtime Mobile（XNNPACK → CPU EP，intra-op 2 线程），
 * 实现 prepare / split；当前版本仅保留接口与 UI 状态骨架，不做实际推理。
 */
interface SeparationEngine {
    /** 加载并校验模型权重（含 SHA256 校验、session 预热）。 */
    suspend fun prepare(model: ModelSpec)

    /** 执行分块推理；onProgress 回传 0~1。 */
    suspend fun split(
        job: SeparationJob,
        onProgress: (Float) -> Unit,
    ): SplitResult
}
