package com.daijin.voiceext.core.haptic

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * 全局触感门控：关闭后屏蔽全 App 触感。
 * 与参考应用同一思路——在主题作用域包裹系统 LocalHapticFeedback，
 * 而不是在每个点击点判断开关。
 */
class GatedHaptic(
    private val delegate: HapticFeedback,
    private val enabled: Boolean,
) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        if (enabled) delegate.performHapticFeedback(hapticFeedbackType)
    }
}
