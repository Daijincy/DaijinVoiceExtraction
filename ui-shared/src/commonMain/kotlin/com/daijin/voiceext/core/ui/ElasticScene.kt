package com.daijin.voiceext.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * 「一镜到底」的底层页面：当二级页面（设置 / 处理中 / 结果 / 新建任务弹窗）打开时，
 * 当前页在弹簧曲线上轻微缩小 + 圆角化 + 动态模糊 + 压暗；
 * 关闭时沿同一弹簧反向弹回。视觉上是同一个连续镜头，而非两张页面在切换。
 */
@Composable
fun ElasticUnderlay(
    active: Boolean,
    modifier: Modifier = Modifier,
    scale: Float = 0.92f,
    cornerRadius: Dp = 30.dp,
    blurRadius: Dp = 18.dp,
    dimAlpha: Float = 0.18f,
    content: @Composable () -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val progress by animateFloatAsState(
        targetValue = if (active && !reduce) 1f else 0f,
        animationSpec = if (reduce) tween(0) else Motion.elasticSpring(),
        label = "elasticUnderlay",
    )
    val s = 1f - (1f - scale) * progress
    val radius = cornerRadius * progress
    val blur = blurRadius * progress

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(radius))
                .then(
                    if (progress > 0.005f) Modifier.blur(blur, BlurredEdgeTreatment.Unbounded)
                    else Modifier,
                ),
        ) {
            content()
        }
        if (progress > 0.005f && dimAlpha > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimAlpha * progress)),
            )
        }
    }
}

/**
 * 二级页面进入/退出曲线：对齐 iOS 桌面（Home Screen）App 打开/收起的弹性缩放：
 * 进入时从略大（1.08）弹性回落到 1，同时淡入 + 轻微横向位移；
 * 退出时向略小（0.94）弹性收走并淡出。关闭全部由 [Motion.elasticSpring] 驱动。
 */
object ElasticTransitions {
    fun enter(push: Boolean, reduce: Boolean): EnterTransition {
        if (reduce) return fadeIn(tween(0))
        return fadeIn(tween(220, easing = Motion.standardEasing)) +
            scaleIn(
                animationSpec = Motion.elasticSpring<Float>(),
                initialScale = if (push) 1.08f else 0.94f,
            ) +
            slideInHorizontally(
                animationSpec = Motion.elasticSpring<IntOffset>(),
                initialOffsetX = { if (push) it / 10 else -it / 10 },
            )
    }

    fun exit(push: Boolean, reduce: Boolean): ExitTransition {
        if (reduce) return fadeOut(tween(0))
        return fadeOut(tween(180, easing = Motion.standardEasing)) +
            scaleOut(
                animationSpec = Motion.elasticSpring<Float>(),
                targetScale = if (push) 0.94f else 1.06f,
            ) +
            slideOutHorizontally(
                animationSpec = Motion.elasticSpring<IntOffset>(),
                targetOffsetX = { if (push) -it / 14 else it / 14 },
            )
    }
}
