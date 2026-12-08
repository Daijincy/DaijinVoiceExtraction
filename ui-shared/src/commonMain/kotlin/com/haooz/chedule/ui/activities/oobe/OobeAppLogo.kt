package com.haooz.chedule.ui.activities.oobe

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import org.jetbrains.compose.resources.imageResource
import com.haooz.chedule.uishared.resources.Res
import com.haooz.chedule.uishared.resources.daijin_oobe_logo

/**
 * 引导页应用图标：圆角化后的 Daijin logo，带极淡外阴影。
 * 字标不再交给光场 shader 绘制（反相会露出黑底），改为这里直接画图。
 */
@Composable
fun OobeAppLogo(
    size: Dp = 132.dp,
    modifier: Modifier = Modifier,
) {
    val image = imageResource(Res.drawable.daijin_oobe_logo)
    val shape: Shape = ContinuousRoundedRectangle(size * 0.225f)
    Image(
        bitmap = image,
        contentDescription = "Daijin 人声分离",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .shadow(18.dp, shape, clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
            .clip(shape),
    )
}
