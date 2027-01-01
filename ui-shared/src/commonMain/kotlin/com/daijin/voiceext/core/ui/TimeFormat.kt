package com.daijin.voiceext.core.ui

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** epoch ms → 本地「MM-dd HH:mm」（跨平台，替代 java.text.SimpleDateFormat）。 */
fun formatShortDateTime(ms: Long): String {
    if (ms <= 0L) return ""
    val dt = runCatching {
        Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
    }.getOrNull() ?: return ""
    val month = (dt.month.ordinal + 1).toString().padStart(2, '0')
    val day = dt.day.toString().padStart(2, '0')
    val hour = dt.hour.toString().padStart(2, '0')
    val minute = dt.minute.toString().padStart(2, '0')
    return "$month-$day $hour:$minute"
}
