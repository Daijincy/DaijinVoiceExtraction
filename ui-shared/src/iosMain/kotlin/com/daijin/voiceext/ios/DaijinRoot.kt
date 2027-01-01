package com.daijin.voiceext.ios

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.ComposeUIViewController
import com.daijin.voiceext.ui.MainShell
import com.haooz.chedule.data.platform.PrivacyConsent
import com.haooz.chedule.ui.activities.oobe.OnboardingFlow
import com.haooz.chedule.ui.theme.CourseScheduleTheme
import com.haooz.nexioui.motion.OOBE_HOME_ENTER_MILLIS
import com.haooz.nexioui.motion.OOBE_HOME_FADE_DELAY_MILLIS
import com.haooz.nexioui.motion.OOBE_HOME_FADE_MILLIS
import com.haooz.nexioui.motion.OobeHomeSpringEasing
import com.haooz.nexioui.motion.OobeSinOutEasing
import kotlinx.coroutines.delay
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController


/**
 * iOS 根界面：与 Android `MainActivity` 的 setContent 逐行对应 ——
 * 首启走原版 OOBE（欢迎/语言 → 协议 → 基础设置 → 完成），完成后主界面以 1.36→1 弹簧承接；
 * 主界面是 [MainShell]（分离 / 模型库 / 历史 + 原版液态玻璃底栏）。
 */
@Composable
fun DaijinRoot() {
    // 对齐 Android MainActivity.onCreate 开头的 PrivacyConsent.refresh()：
    // 先同步从本地读出同意状态，否则每次冷启动都会被误判为「未同意」而重走 OOBE
    PrivacyConsent.refresh()
    CourseScheduleTheme {
        val privacyAgreed by PrivacyConsent.consented.collectAsState()
        var showOnboarding by remember { mutableStateOf(!privacyAgreed) }
        LaunchedEffect(privacyAgreed) {
            if (!privacyAgreed) showOnboarding = true
        }
        var mainContentReady by remember { mutableStateOf(!showOnboarding) }
        var mainContentLoaded by remember { mutableStateOf(!showOnboarding) }
        var onboardingFinishing by remember { mutableStateOf(false) }

        val mainEnterScale by animateFloatAsState(
            targetValue = if (onboardingFinishing || !showOnboarding) 1f else 1.36f,
            animationSpec = tween(OOBE_HOME_ENTER_MILLIS, easing = OobeHomeSpringEasing),
            label = "mainEnterScale",
        )
        val mainEnterAlpha by animateFloatAsState(
            targetValue = if (onboardingFinishing || !showOnboarding) 1f else 0f,
            animationSpec = tween(
                durationMillis = OOBE_HOME_FADE_MILLIS,
                delayMillis = OOBE_HOME_FADE_DELAY_MILLIS,
                easing = OobeSinOutEasing,
            ),
            label = "mainEnterAlpha",
        )
        LaunchedEffect(mainContentReady) {
            if (!mainContentReady) return@LaunchedEffect
            withFrameNanos { }
            withFrameNanos { }
            delay(200)
            mainContentLoaded = true
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (mainContentReady) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = mainEnterAlpha
                            scaleX = mainEnterScale
                            scaleY = mainEnterScale
                        },
                ) {
                    MainShell()
                }
            }
            if (showOnboarding) {
                OnboardingFlow(
                    onFinish = { showOnboarding = false },
                    onFinishStart = { onboardingFinishing = true },
                    onReachedFinishPage = { mainContentReady = true },
                    mainContentLoaded = mainContentLoaded,
                )
            }
        }
    }
}

/** Swift 侧入口：`DaijinRootKt.mainViewController()`。 */
fun mainViewController(): UIViewController = ComposeUIViewController { DaijinRoot() }
