package com.daijin.voiceext.core.ui

import com.daijin.voiceext.platform.HapticKind
import com.daijin.voiceext.platform.HapticNotify
import com.daijin.voiceext.platform.PlatformHaptics

/**
 * 触感总开关：设置页「触感反馈」写入 [enabled]，
 * 全应用触感都经这里走 [PlatformHaptics]（Android: Vibrator；iOS: UINotification/UIImpactFeedbackGenerator）。
 */
object AppHaptics {
    var enabled: Boolean = false

    fun impact(kind: HapticKind = HapticKind.LIGHT) {
        if (enabled) PlatformHaptics.impact(kind)
    }

    fun notify(kind: HapticNotify) {
        if (enabled) PlatformHaptics.notify(kind)
    }

    fun selection() {
        if (enabled) PlatformHaptics.selection()
    }
}
