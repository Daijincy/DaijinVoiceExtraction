package com.daijin.voiceext.core.model

import android.net.Uri

/** 用户导入的音频源（SAF 选择器返回的 uri 句柄 + 抽取出的元数据）。 */
data class AudioSource(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val durationSec: Float,
    val sampleRate: Int,
    val channels: Int,
)
