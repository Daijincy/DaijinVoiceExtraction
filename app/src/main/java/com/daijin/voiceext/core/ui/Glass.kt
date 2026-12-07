package com.daijin.voiceext.core.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * 真玻璃材质（对标参考应用 LiquidGlass 的结构语义）：
 * 内容层把自身绘制记录进 GraphicsLayer；玻璃表面把该层按位置偏移
 * 重绘并施加 RenderEffect 模糊（API 31+），叠加半透明 tint 与高光描边。
 * API < 31 无 RenderEffect，降级为高不透明度表面。
 */
class GlassBackdrop(val layer: GraphicsLayer) {
    /** 内容容器在根坐标系中的位置（玻璃偏移换算用） */
    var contentRect: Rect = Rect.Zero
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** 挂在内容容器上：记录绘制 + 跟踪位置。 */
fun Modifier.recordBackdrop(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.contentRect = it.boundsInRoot() }
    .drawWithContent {
        backdrop.layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
            this@drawWithContent.drawContent()
        }
        drawLayer(backdrop.layer)
    }

/**
 * 玻璃表面容器：真实背景模糊 + tint + 高光边。
 * [isDark] 由调用方按应用主题传入（不依赖系统深色判断）。
 */
@Composable
fun GlassSurface(
    backdrop: GlassBackdrop?,
    shape: Shape,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    blurRadius: Float = 30f,
    content: @Composable BoxScope.() -> Unit,
) {
    var rect by remember { mutableStateOf(Rect.Zero) }
    val realGlass = backdrop != null && Build.VERSION.SDK_INT >= 31

    Box(
        modifier = modifier
            .onGloballyPositioned { rect = it.boundsInRoot() }
            .clip(shape),
    ) {
        if (realGlass && rect.width > 0) {
            val bd = backdrop!!
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        renderEffect = BlurEffect(blurRadius, blurRadius, TileMode.Decal)
                    }
                    .drawBehind {
                        translate(
                            left = bd.contentRect.left - rect.left,
                            top = bd.contentRect.top - rect.top,
                        ) {
                            drawLayer(bd.layer)
                        }
                    },
            )
        }
        val tint = if (realGlass) {
            if (isDark) Color(0xFF26262A).copy(alpha = 0.52f)
            else Color.White.copy(alpha = 0.55f)
        } else {
            if (isDark) Color(0xFF26262A).copy(alpha = 0.94f)
            else Color.White.copy(alpha = 0.96f)
        }
        Box(Modifier.matchParentSize().background(tint))
        val edge = Brush.verticalGradient(
            if (isDark) listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))
            else listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.25f)),
        )
        Box(Modifier.matchParentSize().border(1.dp, edge, shape))
        content()
    }
}