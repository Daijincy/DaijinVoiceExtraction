package com.daijin.voiceext.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Android 后台保活：
 *  - `DaijinKeepAliveService`：前台服务（specialUse），通知常驻并实时显示进度/阶段/ETA，通知带「取消」按钮
 *    （直接回调 KeepAliveHooks.onCancel → ViewModel.cancelCurrent()），切后台/锁屏时进程不被回收、推理继续。
 *  - 可选悬浮窗进度球（SYSTEM_ALERT_WINDOW）：胶囊形小窗显示「分离 42% · 阶段」，可拖动、点击回到 App。
 */
actual object PlatformKeepAlive {

    internal const val CHANNEL_ID = "daijin_jobs"
    internal const val NOTIF_ID = 4201
    internal const val ACTION_START = "com.daijin.voiceext.KEEPALIVE_START"
    internal const val ACTION_STOP = "com.daijin.voiceext.KEEPALIVE_STOP"
    internal const val ACTION_CANCEL = "com.daijin.voiceext.KEEPALIVE_CANCEL"

    @Volatile internal var title: String = ""
    @Volatile internal var detail: String = ""
    @Volatile internal var progress: Float = 0f
    @Volatile internal var stage: String = ""
    @Volatile internal var etaSec: Float = -1f
    @Volatile internal var running = false
    @Volatile internal var floating: Boolean = false
    @Volatile internal var liveActivity: Boolean = false
    @Volatile internal var keepAudio: Boolean = false
    private var overlayView: View? = null

    actual fun isSupported(): Boolean = true

    actual fun requiresFloatingPermission(): Boolean = true

    actual fun hasFloatingPermission(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) true
        else Settings.canDrawOverlays(DaijinAndroid.app)
    }.getOrDefault(false)

    actual fun requestFloatingPermission() {
        runCatching {
            val app = DaijinAndroid.app
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${app.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
        }
    }

    actual fun configure(floating: Boolean, liveActivity: Boolean, keepAudio: Boolean) {
        this.floating = floating
        this.liveActivity = liveActivity
        this.keepAudio = keepAudio
    }

    actual fun start(title: String, detail: String) {
        runCatching {
            val app = DaijinAndroid.app
            this.title = title
            this.detail = detail
            this.progress = 0f
            this.stage = "准备中"
            this.etaSec = -1f
            this.running = true
            ensureChannel(app)
            val intent = Intent(app, DaijinKeepAliveService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent) else app.startService(intent)
        }
    }

    actual fun update(progress: Float, stage: String, etaSec: Float) {
        if (!running) return
        this.progress = progress.coerceIn(0f, 1f)
        if (stage.isNotBlank()) this.stage = stage
        this.etaSec = etaSec
        // 可能从推理线程回调：通知更新与 WindowManager 操作都切回主线程
        mainHandler().post {
            runCatching {
                val app = DaijinAndroid.app
                if (running && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID, buildNotification(app))
                }
                if (running) updateOverlay()
            }
        }
    }

    private fun mainHandler(): android.os.Handler =
        android.os.Handler(android.os.Looper.getMainLooper())

    actual fun stop(done: Boolean, message: String) {
        if (!running) return
        running = false
        runCatching {
            if (done) {
                val app = DaijinAndroid.app
                val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildDoneNotification(app, message.ifBlank { "分离完成" }, true))
            }
            removeOverlay()
            val app = DaijinAndroid.app
            app.stopService(Intent(app, DaijinKeepAliveService::class.java))
            if (done) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID + 1, buildDoneNotification(app, message.ifBlank { "分离完成" }, false))
                }
            }
        }
    }

    internal fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "分离任务",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "后台分离进行中的常驻通知与进度"
                    setShowBadge(false)
                    enableVibration(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun contentIntent(context: Context): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        } ?: Intent()
        return PendingIntent.getActivity(
            context, 1, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelIntent(context: Context): PendingIntent {
        val it = Intent(context, DaijinKeepAliveService::class.java).setAction(ACTION_CANCEL)
        return PendingIntent.getService(
            context, 2, it,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun buildNotification(context: Context): Notification {
        val pct = (progress * 100f).roundToInt().coerceIn(0, 100)
        val eta = if (etaSec > 0f) {
            val s = etaSec.toInt()
            " · 剩余 ${s / 60}:${(s % 60).toString().padStart(2, '0')}"
        } else ""
        val text = "$stage · $pct%$eta"
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            Notification.Builder(context)
        }
        return builder
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(title.ifBlank { "正在分离" })
            .setContentText(text)
            .setSubText(detail)
            .setProgress(100, pct, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(contentIntent(context))
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                    "取消",
                    cancelIntent(context),
                ).build(),
            )
            .build()
    }

    private fun buildDoneNotification(context: Context, message: String, ongoing: Boolean): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            Notification.Builder(context)
        }
        return builder
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(title.ifBlank { "分离完成" })
            .setContentText(message)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setContentIntent(contentIntent(context))
            .build()
    }

    // ── 悬浮窗进度球 ───────────────────────────────────────
    internal fun updateOverlay() {
        if (!floating || !hasFloatingPermission()) {
            removeOverlay()
            return
        }
        val app = DaijinAndroid.app
        val pct = (progress * 100f).roundToInt().coerceIn(0, 100)
        val label = "分离 $pct% · $stage"
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val existing = overlayView as? TextView
        if (existing != null) {
            existing.text = label
            return
        }
        val view = TextView(app).apply {
            text = label
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13f
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(0xCC1C1C1E.toInt())
            }
            elevation = dp(8).toFloat()
            setOnClickListener {
                runCatching { app.startActivity(contentLaunchIntent(app)) }
            }
        }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(96)
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var downTime = 0L
        view.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = params.x; startY = params.y
                    moved = false
                    downTime = SystemClock.uptimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX; val dy = ev.rawY - downY
                    if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) moved = true
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    runCatching { wm.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && SystemClock.uptimeMillis() - downTime < 300) {
                        runCatching { view.performClick() }
                    }
                    true
                }
                else -> false
            }
        }
        runCatching {
            wm.addView(view, params)
            overlayView = view
        }
    }

    internal fun removeOverlay() {
        val v = overlayView ?: return
        overlayView = null
        runCatching {
            val wm = DaijinAndroid.app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.removeView(v)
        }
    }

    internal fun contentLaunchIntent(app: Context): Intent =
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        } ?: Intent()

    private fun dp(v: Int): Int = (v * DaijinAndroid.app.resources.displayMetrics.density).toInt()

    private fun Context.getSystemManager(): Any = getSystemService(Context.NOTIFICATION_SERVICE)
}

/** 前台服务：仅负责把进程钉在前台并承载通知；状态全部放在 [PlatformKeepAlive]。 */
class DaijinKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PlatformKeepAlive.ACTION_CANCEL -> {
                // 通知栏「取消」：先回退到业务层取消推理，状态仍由 PlatformKeepAlive.stop 收尾
                runCatching { KeepAliveHooks.onCancel?.invoke() }
            }
            PlatformKeepAlive.ACTION_STOP -> {
                stopForeground(false)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                PlatformKeepAlive.ensureChannel(this)
                val notif = PlatformKeepAlive.buildNotification(this)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        PlatformKeepAlive.NOTIF_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                    )
                } else {
                    startForeground(PlatformKeepAlive.NOTIF_ID, notif)
                }
                PlatformKeepAlive.updateOverlay()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        PlatformKeepAlive.removeOverlay()
        super.onDestroy()
    }
}
