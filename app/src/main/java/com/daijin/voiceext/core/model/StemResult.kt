package com.daijin.voiceext.core.model

/** 分轨固定编码 key，与主题色一一对应。 */
object StemKeys {
    const val VOCALS = "vocals"
    const val INSTRUMENTAL = "instrumental"
    const val DRUMS = "drums"
    const val BASS = "bass"
    const val OTHER = "other"
}

/** 一条已产出的分轨：轨名 + 导出文件路径。 */
data class StemResult(
    val key: String,
    val label: String,
    val filePath: String,
)
