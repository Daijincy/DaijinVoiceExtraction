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
    val threads: Int = 2,
    /** 0 紧凑(0.125) / 1 均衡(0.25) / 2 宽松(0.5) */
    val overlapLevel: Int = 1,
    val onboarded: Boolean = false,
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
            threads = prefs.getInt("threads", 2),
            overlapLevel = prefs.getInt("overlap", 1),
            onboarded = prefs.getBoolean("onboarded", false),
        ),
    )
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setOnboarded() {
        prefs.edit().putBoolean("onboarded", true).apply()
        _settings.value = _settings.value.copy(onboarded = true)
    }

    fun setTheme(mode: Int) {
        prefs.edit().putInt("theme", mode).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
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