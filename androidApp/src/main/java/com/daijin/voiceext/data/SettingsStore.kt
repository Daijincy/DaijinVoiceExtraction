package com.daijin.voiceext.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用设置（SharedPreferences 持久化）。 */
data class AppSettings(
    /** 0 跟随系统 / 1 浅色 / 2 深色 */
    val themeMode: Int = 0,
    val haptic: Boolean = true,
    /** 0 自动 / 2~4 手动 */
    val threads: Int = 0,
    /** 0 紧凑(0.125) / 1 均衡(0.25) / 2 宽松(0.5) */
    val overlapLevel: Int = 0,
    val onboarded: Boolean = false,
    /** 下载/导入后是否自动校验权重完整 */
    val autoVerify: Boolean = true,
    /** 底栏与卡片是否启用实时模糊玻璃 */
    val glassOn: Boolean = true,
) {
    val overlapFraction: Float
        get() = when (overlapLevel) {
            0 -> 0.125f
            2 -> 0.5f
            else -> 0.25f
        }
}

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("daijin_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(
        AppSettings(
            themeMode = prefs.getInt("theme", 0),
            haptic = prefs.getBoolean("haptic", true),
            threads = prefs.getInt("threads", 0),
            overlapLevel = prefs.getInt("overlap", 0),
            onboarded = prefs.getBoolean("onboarded", false),
            autoVerify = com.haooz.chedule.data.storage.AppStorage.store("app_preferences").getBoolean("auto_verify_model", true),
            glassOn = prefs.getBoolean("glass_on", true),
        ),
    )
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setOnboarded() {
        prefs.edit().putBoolean("onboarded", true).apply()
        _settings.value = _settings.value.copy(onboarded = true)
    }

    fun setTheme(mode: Int) {
        prefs.edit().putInt("theme", mode).apply()
        // 壳子主题读 AppStorage，同步写一份才能即时生效
        com.haooz.chedule.data.storage.AppStorage.store("app_theme_prefs")
            .edit { putString("theme_mode", when (mode) { 1 -> "light"; 2 -> "dark"; else -> "system" }) }
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setAutoVerify(enabled: Boolean) {
        com.haooz.chedule.data.storage.AppStorage.store("app_preferences")
            .edit { putBoolean("auto_verify_model", enabled) }
        _settings.value = _settings.value.copy(autoVerify = enabled)
    }

    fun setGlassOn(enabled: Boolean) {
        prefs.edit().putBoolean("glass_on", enabled).apply()
        _settings.value = _settings.value.copy(glassOn = enabled)
    }

    fun setHaptic(enabled: Boolean) {
        prefs.edit().putBoolean("haptic", enabled).apply()
        _settings.value = _settings.value.copy(haptic = enabled)
    }

    fun setThreads(n: Int) {
        prefs.edit().putInt("threads", n).apply()
        _settings.value = _settings.value.copy(threads = n)
    }

    fun setOverlap(level: Int) {
        prefs.edit().putInt("overlap", level).apply()
        _settings.value = _settings.value.copy(overlapLevel = level)
    }
}