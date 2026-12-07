package com.daijin.voiceext.core.model

enum class JobStatus {
    QUEUED,
    PROCESSING,
    DONE,
    FAILED,
    CANCELED,
}

/** 一次分离任务。持久化与引擎接入后续补齐。 */
data class SeparationJob(
    val id: String,
    val audioName: String,
    val durationSec: Float,
    val modelId: String,
    val status: JobStatus,
    val progress: Float = 0f,
    val createdAt: Long = System.currentTimeMillis(),
    val error: String? = null,
)
