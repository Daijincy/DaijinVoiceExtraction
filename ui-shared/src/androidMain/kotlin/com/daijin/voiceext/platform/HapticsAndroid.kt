package com.daijin.voiceext.platform

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

actual fun isReduceMotionEnabled(): Boolean = runCatching {
    val cr = DaijinAndroid.app.contentResolver
    Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

actual object PlatformHaptics {

    private fun vibrator(): Vibrator? = runCatching {
        val ctx = DaijinAndroid.app
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }.getOrNull()

    private fun oneShot(ms: Long, amplitude: Int) {
        runCatching {
            val v = vibrator() ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    actual fun impact(kind: HapticKind) {
        when (kind) {
            HapticKind.LIGHT -> oneShot(12, 70)
            HapticKind.MEDIUM -> oneShot(18, 120)
            HapticKind.RIGID -> oneShot(24, 200)
            HapticKind.SOFT -> oneShot(10, 45)
        }
    }

    actual fun notify(kind: HapticNotify) {
        runCatching {
            val v = vibrator() ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val timings = when (kind) {
                    HapticNotify.SUCCESS -> longArrayOf(0, 14, 60, 22)
                    HapticNotify.WARNING -> longArrayOf(0, 20, 80, 20)
                    HapticNotify.ERROR -> longArrayOf(0, 34, 50, 34, 50, 34)
                }
                val amps = when (kind) {
                    HapticNotify.SUCCESS -> intArrayOf(0, 140, 0, 200)
                    HapticNotify.WARNING -> intArrayOf(0, 160, 0, 160)
                    HapticNotify.ERROR -> intArrayOf(0, 220, 0, 220, 0, 220)
                }
                v.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(40)
            }
        }
    }

    actual fun selection() = oneShot(8, 50)
}
