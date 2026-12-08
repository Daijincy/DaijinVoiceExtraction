package com.daijin.voiceext

import android.app.Application
import com.daijin.voiceext.core.CrashGuard

class DaijinApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
    }
}