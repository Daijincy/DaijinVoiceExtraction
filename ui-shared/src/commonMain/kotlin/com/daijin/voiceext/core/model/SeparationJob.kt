package com.daijin.voiceext.core.model

import com.daijin.voiceext.platform.PlatformClock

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
    /** 当前阶段文案（解码 / 推理 x/y 块 / 写盘…） */
    val stage: String = "",
    /** 预计剩余秒（-1 = 尚无估算） */
    val etaSec: Float = -1f,
    val chunkDone: Int = 0,
    val chunkTotal: Int = 0,
    val stems: List<StemResult> = emptyList(),
    val createdAt: Long = PlatformClock.nowMillis(),
    val error: String? = null,
) {
    val isActive: Boolean
        get() = status == JobStatus.QUEUED || status == JobStatus.PROCESSING
}
