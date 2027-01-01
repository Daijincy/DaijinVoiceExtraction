package com.daijin.voiceext.platform

import android.app.Application

/**
 * Android 侧应用级上下文持有者。
 * 必须在 `Application.onCreate()` 最前面（或 ContentProvider 初始化前）调用 `DaijinAndroid.init(this)`；
 * ui-shared 里的 Android actual 实现都从这里取 Application，不再往函数签名里传 Context。
 */
object DaijinAndroid {
    private var _app: Application? = null

    val app: Application
        get() = _app ?: error("DaijinAndroid 未初始化：请在 Application.onCreate() 调用 DaijinAndroid.init(this)")

    fun init(application: Application) {
        _app = application
    }
}
