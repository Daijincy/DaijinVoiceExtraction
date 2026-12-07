package com.daijin.voiceext.core.engine

import android.content.Context
import com.daijin.voiceext.core.audio.AudioDecoder
import com.daijin.voiceext.core.audio.PcmClip
import com.daijin.voiceext.core.audio.WavWriter
import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.ModelSpec
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemKeys
import com.daijin.voiceext.core.model.StemResult
import kotlinx.coroutines.delay
import java.io.File

/**
 * 占位引擎：走通解码 → 分块进度 → 分轨写盘全流程，但不做真实分离。
 *
 * 人声轨直通原片，伴奏/其他轨写静音，仅用于联调 UI 与文件链路。
 * 接入 ONNX Runtime 后由 [EngineFactory] 切换实现。
 */
class PlaceholderEngine(private val context: Context) : SeparationEngine {

    private val decoder = AudioDecoder(context)

    override suspend fun prepare(model: ModelSpec) {
        // 占位：无本地权重可加载。
    }

    override suspend fun split(
        job: SeparationJob,
        outputDir: File,
        onProgress: (Float) -> Unit,
    ): SplitResult {
        val decoded = decoder.decode(job.audio.uri)
        val clip = decoded.clip
        val model = CatalogModels.byId(job.modelId)

        val totalFrames = clip.samples.size / clip.channels.coerceAtLeast(1)
        val chunkFrames = ((model?.segmentSec ?: 6f) * clip.sampleRate).toInt()
        var frame = 0
        while (frame < totalFrames) {
            delay(30) // 占位节拍；真实引擎在此跑一块推理
            frame += chunkFrames
            onProgress((frame.toFloat() / totalFrames).coerceIn(0f, 1f))
        }

        outputDir.mkdirs()
        val stems = mutableListOf<StemResult>()

        // 人声：直通占位
        val vocalsFile = File(outputDir, "${job.id}_${StemKeys.VOCALS}.wav")
        WavWriter.write(vocalsFile, clip)
        stems += StemResult(StemKeys.VOCALS, "人声", vocalsFile.absolutePath)

        // 伴奏：静音占位
        val silent = PcmClip(
            FloatArray(clip.samples.size),
            clip.sampleRate,
            clip.channels,
        )
        val instFile = File(outputDir, "${job.id}_${StemKeys.INSTRUMENTAL}.wav")
        WavWriter.write(instFile, silent)
        stems += StemResult(StemKeys.INSTRUMENTAL, "伴奏", instFile.absolutePath)

        // 多轨模型补静音轨（鼓 / 贝斯 / 其他）
        val extraKeys = listOf(StemKeys.DRUMS, StemKeys.BASS, StemKeys.OTHER)
        val extraLabels = listOf("鼓", "贝斯", "其他")
        model?.stems?.forEachIndexed { index, label ->
            if (index < 2) return@forEachIndexed // 前两轨已是人声/伴奏
            val key = extraKeys.getOrNull(index - 2) ?: return@forEachIndexed
            val labelText = extraLabels.getOrNull(index - 2) ?: label
            val file = File(outputDir, "${job.id}_$key.wav")
            WavWriter.write(file, silent)
            stems += StemResult(key, labelText, file.absolutePath)
        }

        return SplitResult(stems)
    }
}
