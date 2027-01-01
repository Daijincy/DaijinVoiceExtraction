package com.daijin.voiceext.platform

/** iOS「减弱动态效果」：开启后所有缩放/模糊/位移动画由 Motion/ElasticUnderlay 降级。 */
actual fun isReduceMotionEnabled(): Boolean =
    platform.UIKit.UIAccessibilityIsReduceMotionEnabled()

/** 触感走 Swift 桥（UIImpactFeedbackGenerator / UINotificationFeedbackGenerator），桥未注册时静默。 */
actual object PlatformHaptics {
    actual fun impact(kind: HapticKind) {
        DaijinIosNative.haptics?.impact(kind.name.lowercase())
    }

    actual fun notify(kind: HapticNotify) {
        DaijinIosNative.haptics?.notify(kind.name.lowercase())
    }

    actual fun selection() {
        DaijinIosNative.haptics?.selection()
    }
}
