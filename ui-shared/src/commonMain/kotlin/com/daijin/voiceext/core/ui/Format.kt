package com.daijin.voiceext.core.ui

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 跨平台数字/时间格式化：不用 String.format（Kotlin/Native 无此 API），保证 iOS 能编译。
 */
fun fmtDec(value: Float, digits: Int = 1): String {
    val scale = when (digits) {
        0 -> 1
        1 -> 10
        2 -> 100
        3 -> 1000
        else -> 10
    }
    val negative = value < 0f
    val scaled = (abs(value) * scale).roundToInt()
    val whole = scaled / scale
    val frac = scaled % scale
    return buildString {
        if (negative) append('-')
        append(whole)
        if (digits > 0) {
            append('.')
            append(frac.toString().padStart(digits, '0'))
        }
    }
}

fun fmtDuration(sec: Float): String {
    val total = sec.toInt().coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

fun fmtClock(sec: Float): String {
    val total = sec.coerceAtLeast(0f).toInt()
    return if (total >= 3600) {
        "${total / 3600}:${((total % 3600) / 60).toString().padStart(2, '0')}:${(total % 60).toString().padStart(2, '0')}"
    } else {
        "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }
}

fun fmtBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val mb = bytes / 1_048_576.0
    return if (mb >= 1.0) "${fmtDec(mb.toFloat(), 1)} MB" else "${fmtDec((bytes / 1024.0).toFloat(), 0)} KB"
}
