package com.daijin.voiceext.core.engine

import android.content.Context

/** 引擎工厂：后续接入 ONNX Runtime 实现后，在此切换默认实现。 */
object EngineFactory {
    fun create(context: Context): SeparationEngine = PlaceholderEngine(context)
}
