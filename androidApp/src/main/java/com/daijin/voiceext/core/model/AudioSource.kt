package com.daijin.voiceext.core.model

import android.net.Uri

/**
 * 用户导入的音频源（SAF 句柄 + 元数据）。
 * 视频文件同样走这里：解码时只取音轨。
 * [trimStartSec] / [trimEndSec] 为框选窗口（秒），0 表示整段。
 */
data class AudioSource(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val durationSec: Float,
    val sampleRate: Int,
    val channels: Int,
    val trimStartSec: Float = 0f,
    val trimEndSec: Float = 0f,
) {
    /** 实际参与分离的时长 */
    val effectiveDurationSec: Float
        get() {
            val end = if (trimEndSec > 0f) trimEndSec else durationSec
            val start = trimStartSec.coerceIn(0f, maxOf(end - 0.1f, 0f))
            return (end - start).coerceAtLeast(0f)
        }

    val isTrimmed: Boolean
        get() = trimStartSec > 0.01f || (trimEndSec > 0f && trimEndSec < durationSec - 0.01f)

    /** 视频来源（用扩展名粗判，仅用于界面文案） */
    val isVideo: Boolean
        get() = displayName.substringAfterLast('.', "").lowercase() in
            setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "flv", "ts", "m4v")
}
