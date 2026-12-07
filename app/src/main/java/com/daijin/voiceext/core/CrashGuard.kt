package com.daijin.voiceext.core

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局崩溃捕获：未处理异常落盘 filesDir/crash/last_crash.txt，
 * 再交还系统默认处理器（正常弹崩溃/退出）。
 * 设置页可查看/复制/清除，便于无 adb 场景定位闪退。
 */
object CrashGuard {

    private fun crashFile(context: Context): File =
        File(context.filesDir, "crash/last_crash.txt")

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val file = crashFile(appContext)
                file.parentFile?.mkdirs()
                file.writeText(
                    buildString {
                        appendLine("time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
                        appendLine("thread: ${thread.name}")
                        appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})")
                        appendLine("abi: ${Build.SUPPORTED_ABIS.joinToString()}")
                        appendLine("heap: max=${Runtime.getRuntime().maxMemory() / 1048576}MB total=${Runtime.getRuntime().totalMemory() / 1048576}MB free=${Runtime.getRuntime().freeMemory() / 1048576}MB")
                        appendLine()
                        appendLine(android.util.Log.getStackTraceString(throwable))
                    },
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun lastCrash(context: Context): String? {
        val file = crashFile(context)
        return if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    fun clear(context: Context) {
        crashFile(context).delete()
    }
}