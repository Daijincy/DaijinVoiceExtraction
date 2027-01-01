package com.daijin.voiceext.data

import com.haooz.chedule.data.storage.AppStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用设置（跨平台键值存储：壳子 AppStorage，Android = SQLite / iOS = SQLite）。 */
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
    /** 后台保活：切到后台后继续分离（Android 前台服务 / iOS 后台音频） */
    val keepAlive: Boolean = true,
    /** Android：额外显示可拖动的悬浮窗进度球（需悬浮窗权限） */
    val floatingBubble: Boolean = false,
    /** iOS：在灵动岛与锁屏显示实时活动进度 */
    val liveActivity: Boolean = true,
    /** iOS：使用后台音频通道保活（静音循环；关闭则切后台时推理会被系统挂起） */
    val backgroundAudio: Boolean = true,
    /** 隐私模式：后台通知 / 灵动岛 / 锁屏只显示「正在处理音频」，不露文件名 */
    val privacyMode: Boolean = false,
    /** iOS 性能档位：0 省电（CPU+神经引擎） / 1 均衡（全部单元） / 2 极致（全部单元+更积极） */
    val perfMode: Int = 1,
    /** 导出格式：0 WAV 无损 / 1 M4A（AAC 256k） */
    val exportFormat: Int = 0,
    /** 导出文件名顺序：0 歌名_轨名 / 1 轨名_歌名 */
    val exportNameOrder: Int = 0,
    /** 分离完成后自动导出到选定文件夹（iOS） */
    val autoExport: Boolean = false,
) {
    /** Core ML computeUnits 字符串（对应 Swift 侧映射） */
    val computeUnits: String
        get() = when (perfMode) {
            0 -> "cpuAndNeuralEngine"
            else -> "all"
        }
    val overlapFraction: Float
        get() = when (overlapLevel) {
            0 -> 0.125f
            2 -> 0.5f
            else -> 0.25f
        }
}

class SettingsStore {

    private val prefs = AppStorage.store("daijin_settings")
    private val appPrefs = AppStorage.store("app_preferences")
    private val themePrefs = AppStorage.store("app_theme_prefs")

    private val _settings = MutableStateFlow(
        AppSettings(
            themeMode = prefs.getInt("theme", 0),
            haptic = prefs.getBoolean("haptic", true),
            threads = prefs.getInt("threads", 0),
            overlapLevel = prefs.getInt("overlap", 0),
            onboarded = prefs.getBoolean("onboarded", false),
            autoVerify = appPrefs.getBoolean("auto_verify_model", true),
            keepAlive = prefs.getBoolean("keep_alive", true),
            floatingBubble = prefs.getBoolean("floating_bubble", false),
            liveActivity = prefs.getBoolean("live_activity", true),
            backgroundAudio = prefs.getBoolean("background_audio", true),
            privacyMode = prefs.getBoolean("privacy_mode", false),
            perfMode = prefs.getInt("perf_mode", 1),
            exportFormat = prefs.getInt("export_format", 0),
            exportNameOrder = prefs.getInt("export_name_order", 0),
            autoExport = prefs.getBoolean("auto_export", false),
        ),
    )
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun setOnboarded() {
        prefs.edit { putBoolean("onboarded", true) }
        _settings.value = _settings.value.copy(onboarded = true)
    }

    fun setTheme(mode: Int) {
        prefs.edit { putInt("theme", mode) }
        // 壳子主题读 AppStorage，同步写一份才能即时生效
        themePrefs.edit {
            putString(
                "theme_mode",
                when (mode) {
                    1 -> "light"
                    2 -> "dark"
                    else -> "system"
                },
            )
        }
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setAutoVerify(enabled: Boolean) {
        appPrefs.edit { putBoolean("auto_verify_model", enabled) }
        _settings.value = _settings.value.copy(autoVerify = enabled)
    }

    fun setHaptic(enabled: Boolean) {
        prefs.edit { putBoolean("haptic", enabled) }
        _settings.value = _settings.value.copy(haptic = enabled)
    }

    fun setKeepAlive(enabled: Boolean) {
        prefs.edit { putBoolean("keep_alive", enabled) }
        _settings.value = _settings.value.copy(keepAlive = enabled)
    }

    fun setFloatingBubble(enabled: Boolean) {
        prefs.edit { putBoolean("floating_bubble", enabled) }
        _settings.value = _settings.value.copy(floatingBubble = enabled)
    }

    fun setLiveActivity(enabled: Boolean) {
        prefs.edit { putBoolean("live_activity", enabled) }
        _settings.value = _settings.value.copy(liveActivity = enabled)
    }

    fun setBackgroundAudio(enabled: Boolean) {
        prefs.edit { putBoolean("background_audio", enabled) }
        _settings.value = _settings.value.copy(backgroundAudio = enabled)
    }

    fun setPrivacyMode(enabled: Boolean) {
        prefs.edit { putBoolean("privacy_mode", enabled) }
        _settings.value = _settings.value.copy(privacyMode = enabled)
    }

    fun setPerfMode(mode: Int) {
        prefs.edit { putInt("perf_mode", mode) }
        _settings.value = _settings.value.copy(perfMode = mode)
    }

    fun setExportFormat(fmt: Int) {
        prefs.edit { putInt("export_format", fmt) }
        _settings.value = _settings.value.copy(exportFormat = fmt)
    }

    fun setExportNameOrder(order: Int) {
        prefs.edit { putInt("export_name_order", order) }
        _settings.value = _settings.value.copy(exportNameOrder = order)
    }

    fun setAutoExport(enabled: Boolean) {
        prefs.edit { putBoolean("auto_export", enabled) }
        _settings.value = _settings.value.copy(autoExport = enabled)
    }

    fun setThreads(n: Int) {
        prefs.edit { putInt("threads", n) }
        _settings.value = _settings.value.copy(threads = n)
    }

    fun setOverlap(level: Int) {
        prefs.edit { putInt("overlap", level) }
        _settings.value = _settings.value.copy(overlapLevel = level)
    }
}
