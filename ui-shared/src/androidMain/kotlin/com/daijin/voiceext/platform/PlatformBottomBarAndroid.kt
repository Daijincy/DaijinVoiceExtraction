package com.daijin.voiceext.platform

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.chedule.ui.components.LiquidGlassBottomBar
import com.haooz.chedule.ui.components.LiquidGlassBottomTab
import com.haooz.softglass.backdrop.GlassBackdrop

/**
 * Android 侧底栏：原样保留液态玻璃自绘底栏（LiquidGlassBottomBar + LiquidGlassBottomTab），
 * 尺寸/位移逻辑与移植前一致。
 */
@Composable
actual fun PlatformBottomBar(
    tabs: List<BottomTabItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier,
) {
    LiquidGlassBottomBar(
        selectedTabIndex = { selectedTab },
        onTabSelected = onTabSelected,
        backdrop = backdrop,
        tabsCount = tabs.size,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            LiquidGlassBottomTab(onClick = { onTabSelected(index) }) {
                BottomTabContent(tab.label, tab.icon, selectedTab == index)
            }
        }
    }
}

/** 底栏单个 Tab 的图标 + 文案（选中态加重）。 */
@Composable
private fun BottomTabContent(label: String, icon: ImageVector, selected: Boolean) {
    Icon(
        imageVector = icon,
        contentDescription = label,
        modifier = Modifier.size(22.dp),
        tint = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = label,
        fontSize = 11.sp,
        color = if (selected) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
