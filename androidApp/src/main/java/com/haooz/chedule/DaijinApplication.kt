package com.haooz.chedule

import android.app.Application
import com.daijin.voiceext.platform.CrashGuard
import com.daijin.voiceext.platform.DaijinAndroid
import com.haooz.chedule.data.AndroidWallpaperBackend
import com.haooz.chedule.data.ScheduleAppearance
import com.haooz.chedule.data.WallpaperStore
import com.haooz.chedule.data.platform.AppFiles
import com.haooz.chedule.data.platform.AppInfo
import com.haooz.chedule.data.platform.FileAppFile
import com.haooz.chedule.data.platform.initDeviceIdentity
import com.haooz.chedule.data.platform.initToast
import com.haooz.chedule.data.storage.AndroidSqlStorage
import com.haooz.chedule.data.storage.AppStorage
import com.haooz.chedule.data.storage.CourseStorage
import com.haooz.chedule.ui.utils.AppMaterialSettings
import com.haooz.chedule.ui.utils.CrashLogHelper
import com.haooz.chedule.ui.utils.PredictiveBackSettings

/**
 * Daijin 人声分离的存储与平台能力接线。
 * 壳子来自 NexioSchedule（AGPL-3.0），此处只保留 UI 壳所需的最小初始化：
 * 键值存储 / 语言 / 外观 / 材质档 / 崩溃记录。课表、天气、MCP、小部件、
 * 穿戴与统计上报一律不接线 —— 本应用不联网上传任何用户数据。
 */
class DaijinApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // 必须先于一切 ui-shared Android actual（它们从 DaijinAndroid 取 Application）
        DaijinAndroid.init(this)
        CrashGuard.install()
        initDeviceIdentity(this)
        AndroidSqlStorage.init(this)
        AppStorage.init { name -> AndroidSqlStorage.store(name) }
        CourseStorage.install { AndroidSqlStorage.courseRows() }
        com.haooz.chedule.i18n.AppLanguage.init(com.haooz.chedule.i18n.LanguageStore.load())
        initToast { message, long ->
            android.widget.Toast.makeText(
                this,
                message,
                if (long) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
        AppInfo.init(
            runCatching {
                packageManager.getPackageInfo(packageName, 0).versionName
            }.getOrNull() ?: "unknown",
        )
        AppFiles.init(
            root = FileAppFile(filesDir),
            readAsset = { name -> assets.open(name).use { it.readBytes() } },
        )
        ScheduleAppearance.init(this)
        // 壁纸后端保留 Kotlin 实现（不依赖 Rust so），玻璃金字塔缺 so 时库内自动回退。
        val wallpaperBackend = AndroidWallpaperBackend()
        WallpaperStore.backend = wallpaperBackend
        WallpaperStore.synchronousLoader = {
            runCatching { wallpaperBackend.loadNow() }.getOrNull()
        }
        PredictiveBackSettings.enabled = AppStorage.store("app_preferences")
            .getBoolean(PredictiveBackSettings.KEY_PREDICTIVE_BACK_ANIMATION, true)
        AppMaterialSettings.load()
        CrashLogHelper.install(this)
    }
}