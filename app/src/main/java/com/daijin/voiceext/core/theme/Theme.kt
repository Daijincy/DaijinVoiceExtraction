package com.daijin.voiceext.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalHapticFeedback
import com.daijin.voiceext.core.haptic.GatedHaptic

private val LightScheme = lightColorScheme(
    background = LightBackground,
    surface = LightSurface,
    surfaceContainer = LightSurfaceContainer,
    onBackground = LightOnBackground,
    onSurface = LightOnSurface,
    onSurfaceVariant = LightOnSurfaceVariant,
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    outline = LightOutline,
)

private val DarkScheme = darkColorScheme(
    background = DarkBackground,
    surface = DarkSurface,
    surfaceContainer = DarkSurfaceContainer,
    onBackground = DarkOnBackground,
    onSurface = DarkOnSurface,
    onSurfaceVariant = DarkOnSurfaceVariant,
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    outline = DarkOutline,
)

/**
 * 应用主题作用域。
 *
 * @param darkTheme 跟随系统传 null 之外的显式值；默认跟随系统
 * @param hapticEnabled 全局触感总开关
 */
@Composable
fun DaijinTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    hapticEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DarkScheme else LightScheme
    val delegate = LocalHapticFeedback.current
    val gated = remember(delegate, hapticEnabled) { GatedHaptic(delegate, hapticEnabled) }

    CompositionLocalProvider(LocalHapticFeedback provides gated) {
        MaterialTheme(
            colorScheme = scheme,
            typography = DaijinTypography,
            content = content,
        )
    }
}
