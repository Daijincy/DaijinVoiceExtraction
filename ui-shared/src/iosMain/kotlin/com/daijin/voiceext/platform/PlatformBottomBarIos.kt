@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.daijin.voiceext.platform

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.haooz.softglass.backdrop.GlassBackdrop

/**
 * iOS 侧底栏：直接用系统原生 UITabBar（而不是在 Compose 里仿画一个）。
 *  - 材质/点击反馈/无障碍朗读都来自 UIKit 本体；
 *  - 选中态由 Compose 状态单向驱动（update），点击回调经 delegate 回到 onTabSelected；
 *  - 文案随 tabs 变化时重建 items，选中项保持在 selectedTab。
 */
@Composable
actual fun PlatformBottomBar(
    tabs: List<BottomTabItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier,
) {
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val delegate = remember { DaijinTabBarDelegate { index -> currentOnTabSelected(index) } }

    UIKitView(
        factory = {
            platform.UIKit.UITabBar().apply {
                this.delegate = delegate
                this.items = buildItems(tabs)
                this.selectedItem = this.items?.getOrNull(selectedTab.coerceIn(0, tabs.lastIndex.coerceAtLeast(0)))
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(50.dp),
        update = { view ->
            if (view is platform.UIKit.UITabBar) {
                val existing = view.items.orEmpty()
                val stale = existing.size != tabs.size ||
                    tabs.indices.any { existing[it].title != tabs[it].label }
                if (stale) {
                    view.items = buildItems(tabs)
                }
                val items = view.items.orEmpty()
                if (items.isNotEmpty()) {
                    val target = items[selectedTab.coerceIn(0, items.lastIndex)]
                    if (view.selectedItem !== target) view.selectedItem = target
                }
            }
        },
    )
}

private fun buildItems(tabs: List<BottomTabItem>): List<platform.UIKit.UITabBarItem> =
    tabs.mapIndexed { index, tab ->
        platform.UIKit.UITabBarItem(
            title = tab.label,
            image = platform.UIKit.UIImage.systemImageNamed(tab.symbol),
            tag = index.toLong(),
        )
    }

private class DaijinTabBarDelegate(
    private val onSelect: (Int) -> Unit,
) : platform.darwin.NSObject(), platform.UIKit.UITabBarDelegateProtocol {
    override fun tabBar(tabBar: platform.UIKit.UITabBar, didSelectItem: platform.UIKit.UITabBarItem) {
        onSelect(didSelectItem.tag.toInt())
    }
}
