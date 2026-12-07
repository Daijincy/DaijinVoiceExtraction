package com.daijin.voiceext.core.engine

import android.content.Context
import com.daijin.voiceext.core.model.ModelDomain
import com.daijin.voiceext.core.model.ModelSpec
import java.io.File

/** 引擎工厂：按模型推理域选择实现。 */
object EngineFactory {

    fun create(
        context: Context,
        model: ModelSpec,
        modelFile: File,
        config: EngineConfig,
    ): SeparationEngine = when (model.domain) {
        ModelDomain.FREQUENCY_DOMAIN -> MdxEngine(context, modelFile, config)
        ModelDomain.WAVEFORM -> WaveformEngine(context, modelFile, model, config)
    }
}