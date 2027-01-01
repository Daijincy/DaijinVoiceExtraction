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
 * 报告输入/输出形状与耗时。Android 校验单个 ONNX 文件（spec.sha256）；
 * iOS 校验 Core ML 包内每个 asset（coreMl.assets），逐文件给出比对结果。
 */
object ModelVerifier {

    data class AssetCheck(
        val name: String,
        val ok: Boolean,
        val sha: String,
        val expected: String,
        val bytes: Long,
    )

    data class Report(
        val ok: Boolean,
        val message: String,
        val sha256: String = "",
        val inputShape: String = "",
        val outputShape: String = "",
        val elapsedMs: Long = 0,
        val assets: List<AssetCheck> = emptyList(),
    )

    suspend fun verify(spec: ModelSpec, filePath: String): Report = withContext(Dispatchers.Default) {
        if (!PlatformFs.exists(filePath)) {
            return@withContext Report(false, "权重文件不存在")
        }
        val coreMl = spec.coreMl
        if (coreMl != null) {
            // iOS：逐 asset 校验（与 ModelFiles.checkLocal 同口径）
            val checks = coreMl.assets.map { asset ->
                val p = filePath + "/" + asset.path
                val exists = PlatformFs.exists(p)
                val sha = if (exists) runCatching { sha256OfFile(p) }.getOrDefault("") else ""
                AssetCheck(
                    name = asset.path,
                    ok = exists && sha.equals(asset.sha256, ignoreCase = true),
                    sha = sha,
                    expected = asset.sha256,
                    bytes = asset.bytes,
                )
            }
            val allOk = checks.all { it.ok }
            val probe: ModelProbeResult = try {
                runModelProbe(spec, filePath)
            } catch (e: Throwable) {
                ModelProbeResult(false, e.message ?: e::class.simpleName ?: "未知错误")
            }
            return@withContext if (!probe.ok) {
                Report(
                    ok = false,
                    message = "检验失败：${probe.message}",
                    inputShape = probe.inputShape,
                    outputShape = probe.outputShape,
                    elapsedMs = probe.elapsedMs,
                    assets = checks,
                )
            } else {
                val hashNote = if (allOk) "全部文件 SHA256 与官方一致" else "有文件 SHA256 不一致，建议重新下载"
                Report(
                    ok = allOk,
                    message = "检验通过 · $hashNote · dummy 推理 ${probe.elapsedMs}ms",
                    sha256 = checks.firstOrNull()?.sha.orEmpty(),
                    inputShape = probe.inputShape,
                    outputShape = probe.outputShape,
                    elapsedMs = probe.elapsedMs,
                    assets = checks,
                )
            }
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
