package com.daijin.voiceext.core.model

enum class JobStatus {
    QUEUED,
    PROCESSING,
    DONE,
    FAILED,
    CANCELED,
}

/** 一次分离任务。 */
data class SeparationJob(
    val id: String,
    val audio: AudioSource,
    val modelId: String,
    val status: JobStatus,
    val progress: Float = 0f,
    val stems: List<StemResult> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val error: String? = null,
) {
    val isActive: Boolean
        get() = status == JobStatus.QUEUED || status == JobStatus.PROCESSING
}
