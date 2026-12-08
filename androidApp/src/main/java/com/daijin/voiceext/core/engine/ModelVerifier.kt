package com.daijin.voiceext.core.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import android.content.Context
import com.daijin.voiceext.core.model.ModelDomain
import com.daijin.voiceext.core.model.ModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest

/**
 * 模型单独检验：SHA256 + 真实 session 加载 + 一次 dummy 推理，
 * 报告输入/输出形状与耗时。用户可在模型页对每个模型单独触发。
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

    suspend fun verify(context: Context, spec: ModelSpec, file: File): Report =
        withContext(Dispatchers.IO) {
            if (!file.exists()) {
                return@withContext Report(false, "权重文件不存在")
            }
            val sha = runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }.getOrDefault("")

            var session: ai.onnxruntime.OrtSession? = null
            try {
                val t0 = System.currentTimeMillis()
                val sess = Ort.createSession(file, threads = 2)
                session = sess
                val env = OrtEnvironment.getEnvironment()
                val inputName = sess.inputNames.first()

                val (shape, data) = when (spec.domain) {
                    ModelDomain.FREQUENCY_DOMAIN ->
                        longArrayOf(1, 4, MdxEngine.DIM_F.toLong(), MdxEngine.DIM_T.toLong()) to
                            FloatArray(4 * MdxEngine.DIM_F * MdxEngine.DIM_T)
                    ModelDomain.WAVEFORM -> {
                        val n = (spec.segmentSec * 44100).toInt()
                        longArrayOf(1, 2, n.toLong()) to FloatArray(2 * n)
                    }
                }
                // 低幅噪声而非全零：避免个别模型对全零输入走特殊分支
                val random = java.util.Random(7)
                for (i in data.indices) data[i] = (random.nextFloat() - 0.5f) * 0.01f

                val outShape = OnnxTensor.createTensor(
                    env, FloatBuffer.wrap(data), shape,
                ).use { tensor ->
                    sess.run(mapOf(inputName to tensor)).use { result ->
                        val outTensor = result.get(0) as OnnxTensor
                        outTensor.info.shape.joinToString("×")
                    }
                }
                val elapsed = System.currentTimeMillis() - t0
                val shaNote = if (spec.sha256 != null) {
                    if (sha.equals(spec.sha256, ignoreCase = true)) "SHA256 与官方一致"
                    else "SHA256 与官方记录不一致（导入/转换版属正常）"
                } else "SHA256 已计算"
                Report(
                    ok = true,
                    message = "检验通过 · $shaNote · dummy 推理 ${elapsed}ms",
                    sha256 = sha,
                    inputShape = shape.joinToString("×"),
                    outputShape = outShape,
                    elapsedMs = elapsed,
                )
            } catch (e: Throwable) {
                Report(false, "检验失败：${e.message ?: e.javaClass.simpleName}", sha256 = sha)
            } finally {
                runCatching { session?.close() }
            }
        }
}