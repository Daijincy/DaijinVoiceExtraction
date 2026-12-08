package com.daijin.voiceext.core.engine

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File

/** ONNX session 创建：优先 XNNPACK EP，失败回退 CPU EP。 */
object Ort {

    fun createSession(file: File, threads: Int): OrtSession {
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(threads)
        opts.setInterOpNumThreads(1)
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        runCatching {
            opts.addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
        }
        return env.createSession(file.absolutePath, opts)
    }
}