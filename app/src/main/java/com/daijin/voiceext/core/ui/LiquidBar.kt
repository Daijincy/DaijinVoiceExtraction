package com.daijin.voiceext.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.launch

/**
 * 液态玻璃底栏。几何与交互时序对齐参考实现（NexioSchedule LiquidGlassBottomBar）：
 *  - 栏高 56dp / 滑块 48dp / 内边距 4dp，tabWidth = (宽 - 8dp) / tabsCount
 *  - 拖动时整条栏按 4dp 幅度做 EaseOut 反向位移，松手 spring(1f, 300f, 0.5f) 回中
 *  - 按压缩放 78f / 56f（约 1.39）作用在滑块，图标同步 lerp(1f, 1.2f, press)
 *  - 玻璃底复用页面录制层（真模糊 + tint + 高光边）
 */
@Composable
fun LiquidGlassBottomBar(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    backdrop: GlassBackdrop?,
    tabsCount: Int,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    barHeight: Dp = 56.dp,
    sliderHeight: Dp = 48.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val maxIndex = (tabsCount - 1).coerceAtLeast(0)
    val latestSelected by rememberUpdatedState(selectedTabIndex)
    var currentIndex by remember(tabsCount) {
        mutableIntStateOf(latestSelected().coerceIn(0, maxIndex))
    }
    val position = remember(tabsCount) { Animatable(latestSelected().toFloat()) }
    val press = remember { Animatable(0f) }
    val pill: Shape = remember { RoundedCornerShape(percent = 50) }

    LaunchedEffect(tabsCount) {
        snapshotFlow { latestSelected() }.collect { index ->
            val target = index.coerceIn(0, maxIndex)
            if (target != currentIndex) {
                currentIndex = target
                position.animateTo(target.toFloat(), spring(0.86f, 380f, 0.75f))
            }
        }
    }

    val handleColor =
        if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    val borderColor = Color.White.copy(alpha = 0.55f)

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val density = LocalDensity.current
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val tabWidth = with(density) { (constraints.maxWidth.toFloat() - 8.dp.toPx()) / tabsCount }
        var dragAccum by remember { mutableFloatStateOf(0f) }

        // 拖动位移：4dp * sign(x) * EaseOut(|x|)，即拖得越远位移越收敛
        val panelOffset by remember {
            derivedStateOf {
                val fraction = (dragAccum / constraints.maxWidth.toFloat()).coerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .graphicsLayer { translationX = panelOffset },
        ) {
            GlassSurface(
                backdrop = backdrop,
                shape = pill,
                isDark = isDark,
                modifier = Modifier.fillMaxSize(),
                blurRadius = 32f,
            ) {}

            // 选中滑块：画在图标之下，图标压在它上面
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        translationX = if (isLtr) {
                            position.value * tabWidth
                        } else {
                            size.width - (position.value + 1f) * tabWidth
                        }
                        val s = 1f + (78f / 56f - 1f) * press.value
                        scaleX = s
                        scaleY = s
                    }
                    .height(sliderHeight)
                    .fillMaxWidth(1f / tabsCount)
                    .clip(pill)
                    .background(handleColor),
            )

            Row(
                Modifier
                    .fillMaxSize()
                    .pointerInput(tabsCount, tabWidth) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragAccum = 0f
                                scope.launch { press.animateTo(1f, tween(110)) }
                            },
                            onDragEnd = {
                                val target = position.value.roundToInt().coerceIn(0, maxIndex)
                                currentIndex = target
                                dragAccum = 0f
                                scope.launch {
                                    position.animateTo(target.toFloat(), spring(1f, 300f, 0.5f))
                                    press.animateTo(0f, tween(180))
                                }
                                if (target != latestSelected()) onTabSelected(target)
                            },
                            onDragCancel = {
                                dragAccum = 0f
                                scope.launch { press.animateTo(0f, tween(180)) }
                            },
                            onHorizontalDrag = { _, delta ->
                                dragAccum += delta
                                val next = (position.value + delta / tabWidth * if (isLtr) 1f else -1f)
                                    .coerceIn(0f, maxIndex.toFloat())
                                scope.launch { position.snapTo(next) }
                            },
                        )
                    }
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(
                    LocalLiquidTabScale provides { lerp(1f, 1.2f, press.value) },
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, content = content)
                }
            }
        }
    }
}

internal val LocalLiquidTabScale = staticCompositionLocalOf { { 1f } }

/** 底栏单个 Tab：点击选中，按下时随滑块放大。 */
@Composable
fun RowScope.LiquidGlassBottomTab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scale = LocalLiquidTabScale.current
    Column(
        modifier
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val current = scale()
                scaleX = current
                scaleY = current
            }
            .clip(RoundedCornerShape(percent = 50))
            .pointerInput(Unit) { detectTapGestures { onClick() } },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
