package com.haooz.chedule.ui.activities

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.runtime.withFrameNanos

/**
 * 单宿主 Activity：首启走原版 OOBE（欢迎/语言 → 协议 → 基础设置 → 完成），
 * 完成页「开始使用」等主界面首帧就绪后，主界面以 1.36→1 弹簧弹出承接形变退场。
 * 主界面内容替换为 Daijin 人声分离壳（分离 / 模型库 / 历史 + 原版液态玻璃底栏）。
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MAIN_TAB = "extra_main_tab"

        fun setTaskExcludedFromRecents(context: Context, hidden: Boolean) {
            runCatching {
                val manager = context.getSystemService(ActivityManager::class.java)
                val appTask = manager.appTasks.firstOrNull { task ->
                    task.taskInfo?.baseIntent?.component?.packageName == context.packageName
                } ?: manager.appTasks.firstOrNull()
                appTask?.setExcludeFromRecents(hidden)
            }
        }
    }

    var isInFreeformWindow by mutableStateOf(false)
        private set

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        isInFreeformWindow = isInMultiWindowMode
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PrivacyConsent.refresh()

        setContent {
            CourseScheduleTheme {
                val privacyAgreed by PrivacyConsent.consented.collectAsState()
                var showOnboarding by remember { mutableStateOf(!privacyAgreed) }
                LaunchedEffect(privacyAgreed) {
                    if (!privacyAgreed) showOnboarding = true
                }
                // 引导到达末页前不组合主内容；首帧绘制完成后才显示「开始使用」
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
    }
}