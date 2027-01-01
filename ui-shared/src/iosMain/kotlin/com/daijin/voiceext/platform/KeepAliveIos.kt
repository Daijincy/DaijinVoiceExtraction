package com.daijin.voiceext.platform

import kotlin.concurrent.Volatile

/**
 * iOS 后台保活 / 进度外显：
 *  - ActivityKit 实时活动：锁屏与灵动岛实时显示分离进度/阶段/剩余时间（由 `DaijinKeepAliveBridge.swift` 实现）。
 *  - 后台音频保活：分离期间播放循环静音（AVAudioSession playback + UIBackgroundModes: audio），
 *    切后台/锁屏后推理不中断；结束任务时立即停止。
 *  - 完成时若 App 在后台，发一条本地通知（由 Swift 侧调度）。
 *  - 悬浮窗概念在 iOS 不存在，以灵动岛/实时活动替代。
 */
actual object PlatformKeepAlive {

    private var liveActivity: Boolean = true
    private var keepAudio: Boolean = true
    @Volatile private var running: Boolean = false

    private fun bridge(): DaijinIosKeepAliveBridge? = DaijinIosNative.keepAlive

    actual fun isSupported(): Boolean = runCatching { bridge()?.isAvailable() == true }.getOrDefault(false)

    actual fun requiresFloatingPermission(): Boolean = false

    actual fun hasFloatingPermission(): Boolean = true

    actual fun requestFloatingPermission() {
        runCatching { PlatformInfo.openAppSettings() }
    }

    actual fun configure(floating: Boolean, liveActivity: Boolean, keepAudio: Boolean) {
        this.liveActivity = liveActivity
        this.keepAudio = keepAudio
    }

    actual fun start(title: String, detail: String) {
        runCatching {
            running = true
            bridge()?.start(title, detail, liveActivity, keepAudio)
        }
    }

    actual fun update(progress: Float, stage: String, etaSec: Float) {
        if (!running) return
        runCatching { bridge()?.update(progress.coerceIn(0f, 1f), stage, etaSec) }
    }

    actual fun stop(done: Boolean, message: String) {
        if (!running) return
        running = false
        runCatching { bridge()?.end(done, message) }
    }
}
