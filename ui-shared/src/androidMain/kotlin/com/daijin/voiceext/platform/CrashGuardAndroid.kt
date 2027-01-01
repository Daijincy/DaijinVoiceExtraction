package com.daijin.voiceext.platform

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局崩溃捕获：未处理异常落盘 filesDir/crash/last_crash.txt，
 * 再交还系统默认处理器（正常弹崩溃/退出）。
 * 设置页可查看/复制/清除，便于无 adb 场景定位闪退。
 */
actual object CrashGuard {

    private fun crashFile(): File =
        File(DaijinAndroid.app.filesDir, "crash/last_crash.txt")

    actual fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val file = crashFile()
                file.parentFile?.mkdirs()
                file.writeText(
                    buildString {
                        appendLine("time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
                        appendLine("thread: ${thread.name}")
                        appendLine("device: ${PlatformInfo.deviceSummary()}")
                        appendLine()
                        appendLine(android.util.Log.getStackTraceString(throwable))
                    },
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    actual fun lastCrash(): String? {
        val file = crashFile()
        return if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    actual fun clear() {
        runCatching { crashFile().delete() }
    }
}
