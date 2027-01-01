package com.daijin.voiceext.core.engine

import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.platform.ModelProbeResult
import com.daijin.voiceext.platform.PlatformFs
import com.daijin.voiceext.platform.runModelProbe
import com.daijin.voiceext.platform.sha256OfFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 模型单独检验：SHA256 + 真实加载 + 一次 dummy 推理，
 * 报告输入/输出形状与耗时。用户可在模型页对每个模型单独触发。
 * 平台差异收在 [runModelProbe]：Android 走 ONNX Runtime，iOS 走 Core ML。
 */
object ModelVerifier {

    data class Report(
        val ok: Boolean,
        val message: String,
        val sha256: String = "",
        val inputShape: String = "",
        val outputShape: String = "",
        val elapsedMs: Long = 0,
    )

    suspend fun verify(spec: ModelSpec, filePath: String): Report = withContext(Dispatchers.Default) {
        if (!PlatformFs.exists(filePath)) {
            return@withContext Report(false, "权重文件不存在")
        }
        val sha = runCatching { sha256OfFile(filePath) }.getOrDefault("")
        val probe: ModelProbeResult = try {
            runModelProbe(spec, filePath)
        } catch (e: Throwable) {
            ModelProbeResult(false, e.message ?: e::class.simpleName ?: "未知错误")
        }
        try {
            if (!probe.ok) {
                Report(false, "检验失败：${probe.message}", sha256 = sha)
            } else {
                val shaNote = if (spec.sha256 != null) {
                    if (sha.equals(spec.sha256, ignoreCase = true)) "SHA256 与官方一致"
                    else "SHA256 与官方记录不一致（导入/转换版属正常）"
                } else "SHA256 已计算"
                Report(
                    ok = true,
                    message = "检验通过 · $shaNote · dummy 推理 ${probe.elapsedMs}ms",
                    sha256 = sha,
                    inputShape = probe.inputShape,
                    outputShape = probe.outputShape,
                    elapsedMs = probe.elapsedMs,
                )
            }
        } catch (e: Throwable) {
            Report(false, "检验失败：${e.message ?: e::class.simpleName}", sha256 = sha)
        }
    }
}
