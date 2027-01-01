package com.daijin.voiceext.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.daijin.voiceext.core.ui.DaijinGlassBottomBar
import com.haooz.softglass.backdrop.GlassBackdrop

/** Android 侧底栏：原样保留液态玻璃自绘底栏（LiquidGlassBottomBar），再点当前 tab 会触发 reselect 回顶。 */
@Composable
actual fun PlatformBottomBar(
    tabs: List<BottomTabItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onTabReselected: () -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier,
) {
    DaijinGlassBottomBar(
        tabs = tabs,
        selectedTab = selectedTab,
        onTabSelected = onTabSelected,
        onTabReselected = onTabReselected,
        backdrop = backdrop,
        modifier = modifier,
    )
}
