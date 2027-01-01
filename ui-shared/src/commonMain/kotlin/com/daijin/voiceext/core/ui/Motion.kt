package com.daijin.voiceext.core.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 全局动效 token：所有页面/控件共用同一套时长、曲线与弹簧，
 * 保证「一镜到底」的节奏一致；改一处即可全局调优。
 * 曲线形状对齐 iOS 桌面（Home Screen）交互动效：进入快、收尾慢、带轻微弹性回弹。
 */
object Motion {
    /** 微交互（按压高亮、图标切换） */
    const val QUICK_MS = 150
    /** 标准过渡（淡入淡出、颜色/布局变化） */
    const val STANDARD_MS = 260
    /** 强调过渡（整页/覆盖层进入） */
    const val EMPHASIZED_MS = 380
    /** 底部弹窗 */
    const val SHEET_MS = 420

    /** iOS 式缓动：起步快、中段平滑、收尾极轻 */
    val standardEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    val emphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val snappyEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** 快速弹簧（按钮抬起、icon 切换） */
    fun <T> fastSpring(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = 900f)

    /** 弹性弹簧（一镜到底：页面缩放/虚化、底栏滑入） */
    fun <T> elasticSpring(): SpringSpec<T> = spring(dampingRatio = 0.74f, stiffness = 320f)

    /** 柔和弹簧（卡片高度、列表布局） */
    fun <T> softSpring(): SpringSpec<T> = spring(dampingRatio = 0.88f, stiffness = 240f)
}

/** iOS「减弱动态效果」/ Android 移除动画：为 true 时所有位移、缩放、模糊动画降级为瞬时或纯淡入。 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** 弹性缩放在 Reduce Motion 下退化为 1（不做缩放）。 */
fun motionScaleFactor(reduceMotion: Boolean): Float = if (reduceMotion) 0.0f else 1.0f
