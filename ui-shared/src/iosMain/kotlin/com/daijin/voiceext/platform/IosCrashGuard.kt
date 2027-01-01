@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.daijin.voiceext.platform

import kotlinx.cinterop.staticCFunction
import platform.Foundation.NSSetUncaughtExceptionHandler
import platform.Foundation.NSException

/**
 * iOS 崩溃日志：注册 ObjC 未捕获异常处理器，把异常写到 Documents/crash/last_crash.txt。
 * （Kotlin 侧未捕获异常最终会 abort 成 SIGABRT，这类崩溃由系统 Crash Report 记录；
 * Swift 桥里也可以在 catch 后调用 [record] 补记业务错误。）
 */
actual object CrashGuard {

    private fun crashFile(): String = PlatformPaths.filesDir() + "/crash/last_crash.txt"

    actual fun install() {
        NSSetUncaughtExceptionHandler(daijinUncaughtHandler)
    }

    /** 追加一条崩溃/错误记录（供 Swift 侧调用）。 */
    fun record(text: String) {
        runCatching {
            val file = crashFile()
            val header = "time: ${PlatformClock.nowMillis()}\ndevice: ${PlatformInfo.deviceSummary()}\n\n"
            PlatformFs.writeText(file, header + text)
        }
    }

    actual fun lastCrash(): String? = PlatformFs.readText(crashFile())

    actual fun clear() {
        PlatformFs.delete(crashFile())
    }
}

/** 顶层 staticCFunction：不能捕获上下文，只通过 CrashGuard 单例写入。 */
private val daijinUncaughtHandler = staticCFunction<NSException?, Unit> { ex ->
    val name = ex?.name ?: "NSException"
    val reason = ex?.reason ?: ""
    val stack = ex?.callStackSymbols?.joinToString("\n") ?: ""
    CrashGuard.record("$name: $reason\n$stack")
}
