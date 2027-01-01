package com.daijin.voiceext.platform

import com.haooz.chedule.data.IosWallpaperBackend
import com.haooz.chedule.data.NexioNative
import com.haooz.chedule.data.WallpaperStore
import com.haooz.chedule.data.platform.AppFiles
import com.haooz.chedule.data.platform.AppInfo
import com.haooz.chedule.data.platform.NsFileAppFile
import com.haooz.chedule.data.platform.defaultDocumentsDir
import com.haooz.chedule.data.storage.AppStorage
import com.haooz.chedule.data.storage.CourseStorage
import com.haooz.chedule.data.storage.IosSqlStorage
import com.haooz.chedule.i18n.AppLanguage
import com.haooz.chedule.i18n.LanguageStore
import com.haooz.chedule.ui.utils.AppMaterialSettings
import com.haooz.chedule.ui.utils.IosToast
import com.haooz.softglass.glass.SoftGlassBackdropAccelerator
import platform.Foundation.NSBundle


/**
 * iOS 启动注入：对应 Android `DaijinApplication.onCreate()`，必须在 Swift `@main` 的 `init()` 中、
 * 任何 Compose 调用之前执行。函数名不能以 `init` 开头（Kotlin/Native 导出 ObjC 时会当成构造器）。
 *
 * 与 Android 的差异：iOS 没有壁纸/课程提醒/Widget 等壳子能力，只初始化共享层真正依赖的几项：
 * AppInfo（版本号）、AppStorage（SQLite 键值，设置/任务/语言共用）、CourseStorage（OOBE 等壳子页面读）、
 * AppMaterialSettings（材质档位）、AppLanguage（i18n 镜像）、AppFiles（Shell 文件抽象）、
 * 壁纸后端 + 柔光玻璃 Rust 金字塔加速（液态玻璃底栏必需）、原生提示条、崩溃日志。
 */
fun bootstrapDaijinIos() {
    val version = NSBundle.mainBundle
        .objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "1.0.0"
    AppInfo.init(version)

    AppStorage.init { name -> IosSqlStorage.store(name) }
    CourseStorage.install { IosSqlStorage.courseRows() }

    AppMaterialSettings.load()
    AppLanguage.init(LanguageStore.load())

    AppFiles.init(
        root = NsFileAppFile(defaultDocumentsDir()),
        readAsset = { path -> error("内置资源缺失：$path") },
    )

    val wallpaperBackend = IosWallpaperBackend()
    WallpaperStore.backend = wallpaperBackend
    WallpaperStore.synchronousLoader = { wallpaperBackend.loadNow() }

    SoftGlassBackdropAccelerator.pyramidBuilder = { pixels, width, height, levelCount, blurRadius ->
        NexioNative.buildPyramid(pixels, width, height, levelCount, blurRadius)
    }
    WallpaperStore.lightnessSampler = { image -> NexioNative.measureLightness(image) }

    IosToast.install()
    CrashGuard.install()
}
