package com.daijin.voiceext.core.ui

import androidx.compose.foundation.layout.RowScope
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
import com.daijin.voiceext.platform.BottomTabItem
import com.haooz.chedule.ui.components.LiquidGlassBottomBar
import com.haooz.chedule.ui.components.LiquidGlassBottomTab
import com.haooz.softglass.backdrop.GlassBackdrop

/**
 * 原版液态玻璃底栏（Android 始终使用；iOS 17/18 作为系统原生新 tab bar 的回退实现）。
 */
@Composable
fun DaijinGlassBottomBar(
    tabs: List<BottomTabItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onTabReselected: () -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier,
) {
    LiquidGlassBottomBar(
        selectedTabIndex = { selectedTab },
        onTabSelected = { index ->
            if (index == selectedTab) onTabReselected() else onTabSelected(index)
        },
        backdrop = backdrop,
        tabsCount = tabs.size,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        tabs.forEachIndexed { index, tab ->
            LiquidGlassBottomTab(onClick = {
                if (index == selectedTab) onTabReselected() else onTabSelected(index)
            }) {
                BottomTabContent(tab.label, tab.icon, selectedTab == index)
            }
        }
    }
}

/** 底栏单个 Tab 的图标 + 文案（选中态加重）。 */
@Composable
private fun RowScope.BottomTabContent(label: String, icon: ImageVector, selected: Boolean) {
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
