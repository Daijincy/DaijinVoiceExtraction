package com.daijin.voiceext.platform

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.daijin.voiceext.core.engine.EngineConfig
import com.daijin.voiceext.core.engine.MdxEngine
import com.daijin.voiceext.core.engine.Ort
import com.daijin.voiceext.core.engine.SeparationEngine
import com.daijin.voiceext.core.engine.WaveformEngine
import com.daijin.voiceext.core.model.ModelDomain
import com.daijin.voiceext.core.model.ModelSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.util.Random

actual fun createSeparationEngine(
    model: ModelSpec,
    modelFile: String,
    config: EngineConfig,
): SeparationEngine = when (model.domain) {
    ModelDomain.FREQUENCY_DOMAIN -> MdxEngine(File(modelFile), config)
    ModelDomain.WAVEFORM -> WaveformEngine(File(modelFile), model, config)
}

/** 真加载 session + 一次 dummy 推理：验证权重可推理，报告输入/输出形状与耗时。 */
actual suspend fun runModelProbe(model: ModelSpec, modelFile: String): ModelProbeResult =
    withContext(Dispatchers.IO) {
        val file = File(modelFile)
        if (!file.exists()) return@withContext ModelProbeResult(false, "权重文件不存在")
        var session: OrtSession? = null
        try {
            val t0 = System.currentTimeMillis()
            val sess = Ort.createSession(file, threads = 2)
            session = sess
            val env = OrtEnvironment.getEnvironment()
            val inputName = sess.inputNames.first()

            val (shape, data) = when (model.domain) {
                ModelDomain.FREQUENCY_DOMAIN ->
                    longArrayOf(1, 4, MdxEngine.DIM_F.toLong(), MdxEngine.DIM_T.toLong()) to
                        FloatArray(4 * MdxEngine.DIM_F * MdxEngine.DIM_T)
                ModelDomain.WAVEFORM -> {
                    val n = (model.segmentSec * 44100).toInt()
                    longArrayOf(1, 2, n.toLong()) to FloatArray(2 * n)
                }
            }
            // 低幅噪声而非全零：避免个别模型对全零输入走特殊分支
            val random = Random(7)
            for (i in data.indices) data[i] = (random.nextFloat() - 0.5f) * 0.01f

            val outShape = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { tensor ->
                sess.run(mapOf(inputName to tensor)).use { result ->
                    val outTensor = result.get(0) as OnnxTensor
                    outTensor.info.shape.joinToString("×")
                }
            }
            ModelProbeResult(
                ok = true,
                message = "ONNX 模型已加载并完成 dummy 推理",
                inputShape = shape.joinToString("×"),
                outputShape = outShape,
                elapsedMs = System.currentTimeMillis() - t0,
            )
        } catch (e: Throwable) {
            ModelProbeResult(false, e.message ?: e.javaClass.simpleName ?: "未知错误")
        } finally {
            runCatching { session?.close() }
        }
    }
