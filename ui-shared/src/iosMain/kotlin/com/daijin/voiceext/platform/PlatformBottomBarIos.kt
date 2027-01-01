@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.daijin.voiceext.platform

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.daijin.voiceext.core.ui.DaijinGlassBottomBar
import com.haooz.softglass.backdrop.GlassBackdrop
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIDevice
import platform.UIKit.UIColor
import platform.darwin.NSObject


/**
 * iOS 侧底栏：
 *  - iOS 26+：直接用系统原生 UITabBar（Liquid Glass 材质、原生按压反馈、VoiceOver 原生可达），
 *    经 UIKitView 嵌入 Compose；选中态由 Compose 状态单向驱动，点击经 delegate 回到 onTabSelected，
 *    再点当前 tab 触发 onTabReselected（回顶）。
 *  - iOS 17/18：原生新样式不存在，回退到与 Android 同一份液态玻璃自绘底栏（DaijinGlassBottomBar）。
 */
@Composable
actual fun PlatformBottomBar(
    tabs: List<BottomTabItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onTabReselected: () -> Unit,
    backdrop: GlassBackdrop,
    modifier: Modifier,
) {
    if (!supportsNativeTabBar()) {
        DaijinGlassBottomBar(
            tabs = tabs,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            onTabReselected = onTabReselected,
            backdrop = backdrop,
            modifier = modifier,
        )
        return
    }

    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val currentOnTabReselected by rememberUpdatedState(onTabReselected)
    val currentSelected by rememberUpdatedState(selectedTab)
    val delegate = remember {
        DaijinTabBarDelegate(
            onSelect = { index ->
                if (index == currentSelected) currentOnTabReselected() else currentOnTabSelected(index)
            },
        )
    }
    val accent = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant

    UIKitView(
        factory = {
            platform.UIKit.UITabBar().apply {
                this.delegate = delegate
                this.items = buildItems(tabs)
                val items = (this.items as? List<*>)?.filterIsInstance<platform.UIKit.UITabBarItem>().orEmpty()
                this.selectedItem = items.getOrNull(selectedTab.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
                this.tintColor = accent.toUIColor()
                this.unselectedItemTintColor = inactive.toUIColor()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(49.dp),
        update = { view ->
            if (view is platform.UIKit.UITabBar) {
                val existing = (view.items as? List<*>)?.filterIsInstance<platform.UIKit.UITabBarItem>().orEmpty()
                val stale = existing.size != tabs.size ||
                    tabs.indices.any { existing[it].title != tabs[it].label }
                if (stale) {
                    view.items = buildItems(tabs)
                }
                val items = (view.items as? List<*>)?.filterIsInstance<platform.UIKit.UITabBarItem>().orEmpty()
                if (items.isNotEmpty()) {
                    val target = items[selectedTab.coerceIn(0, items.lastIndex)]
                    if (view.selectedItem !== target) view.selectedItem = target
                }
                view.tintColor = accent.toUIColor()
                view.unselectedItemTintColor = inactive.toUIColor()
                items.forEachIndexed { index, item ->
                    item.accessibilityLabel = tabs.getOrNull(index)?.label
                }
            }
        },
        properties = UIKitInteropProperties(isNativeAccessibilityEnabled = true),
    )
}

/** iOS 26 起才有系统级 Liquid Glass tab bar 样式；17/18 回退 Compose 玻璃底栏。 */
private fun supportsNativeTabBar(): Boolean {
    val major = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0
    return major >= 26
}

private fun buildItems(tabs: List<BottomTabItem>): List<platform.UIKit.UITabBarItem> =
    tabs.mapIndexed { index, tab ->
        val config = platform.UIKit.UIImageSymbolConfiguration
            .configurationWithPointSize(pointSize = 24.0, weight = platform.UIKit.UIImageSymbolWeightMedium)
        platform.UIKit.UITabBarItem(
            title = tab.label,
            image = platform.UIKit.UIImage.systemImageNamed(tab.symbol, withConfiguration = config),
            tag = index.toLong(),
        )
    }

private fun androidx.compose.ui.graphics.Color.toUIColor(): UIColor =
    UIColor(red = red.toDouble(), green = green.toDouble(), blue = blue.toDouble(), alpha = alpha.toDouble())

private class DaijinTabBarDelegate(
    private val onSelect: (Int) -> Unit,
) : NSObject(), platform.UIKit.UITabBarDelegateProtocol {
    override fun tabBar(tabBar: platform.UIKit.UITabBar, didSelectItem: platform.UIKit.UITabBarItem) {
        onSelect(didSelectItem.tag.toInt())
    }
}
