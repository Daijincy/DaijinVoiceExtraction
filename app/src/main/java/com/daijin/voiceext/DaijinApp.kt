package com.daijin.voiceext

import android.app.Application

/**
 * Application 入口。
 * 后续在此初始化：模型仓库、任务持久化、引擎单例、主题偏好读取。
 */
class DaijinApp : Application() {
    override fun onCreate() {
        super.onCreate()
    }
}
