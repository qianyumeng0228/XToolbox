package com.xtoolbox.app.core.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.ServiceCompat
import com.xtoolbox.app.MainActivity
import com.xtoolbox.app.R
import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.shell.SystemProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 悬浮窗前台服务（§5.4 悬浮窗规范）。
 *
 * WindowManager + TYPE_APPLICATION_OVERLAY + TextView（轻量，避免 ComposeView 的浮动成本）；
 * 默认显示 FPS + CPU 温度 + 当前频率；可拖动、双击折叠为小圆点；采样三档 250/500/1000ms。
 * 合规：Android 12+ 前台服务类型 dataSync + 常驻通知；屏幕关闭由 SystemPowerManager 暂停采样。
 */
class OverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var sampleMs: Long = 500L

    private var lastFrameTimeNanos = 0L
    private var fps = 0.0
    private var lastTemp = "--"
    private var lastFreq = "--"
    private var lastMem = "--"

    companion object {
        const val CHANNEL_ID = "xtoolbox_overlay"
        const val EXTRA_SAMPLE_MS = "sample_ms"
        private const val NOTIFICATION_ID = 0x0F10

        fun start(context: Context, sampleMs: Long = 500L) {
            val intent = Intent(context, OverlayService::class.java)
                .putExtra(EXTRA_SAMPLE_MS, sampleMs)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getLongExtra(EXTRA_SAMPLE_MS, 500L)?.let {
            sampleMs = it.coerceIn(250L, 1000L)
        }
        if (overlayView == null) {
            addOverlay()
        }
        startSampling()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        overlayView = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "悬浮窗指标",
                NotificationManager.IMPORTANCE_LOW,
            )
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("X工具箱 悬浮窗运行中")
            .setContentText("显示 FPS / 温度 / 频率")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun addOverlay() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val textView = TextView(this).apply {
            text = "加载中…"
            textSize = 11f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0x99000000.toInt())
            setPadding(10, 6, 10, 6)
            isClickable = true
            isFocusable = true
        }
        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 12
            y = 220
        }
        textView.setOnTouchListener(makeDragListener(params))
        textView.setOnClickListener { toggleCollapse(textView) }
        runCatching { windowManager?.addView(textView, params) }
        overlayView = textView
        startFpsCallback()
    }

    /** FPS 帧回调：屏幕关闭时 Choreographer 自动暂停（满足 §5.4 锁屏暂停） */
    private fun startFpsCallback() {
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            private var frameCount = 0
            private var frameStart = 0L

            override fun doFrame(frameTimeNanos: Long) {
                if (frameStart == 0L) {
                    frameStart = frameTimeNanos
                    frameCount = 0
                }
                frameCount++
                val elapsed = (frameTimeNanos - frameStart) / 1_000_000_000.0
                if (elapsed >= 0.5) {
                    fps = frameCount / elapsed
                    frameCount = 0
                    frameStart = frameTimeNanos
                }
                Choreographer.getInstance().postFrameCallback(this)
            }
        })
    }

    /** 拖动实现（相对坐标 0-1 归一化的原始像素逻辑，改用手势位移） */
    private fun makeDragListener(params: WindowManager.LayoutParams): View.OnTouchListener =
        object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f
            private var dragging = false

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        dragging = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) dragging = true
                        if (dragging) {
                            params.x = initialX + dx
                            params.y = initialY + dy
                            runCatching { windowManager?.updateViewLayout(v, params) }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        // 拖动结束时消耗事件，避免触发点击折叠
                        return dragging
                    }
                }
                return false
            }
        }

    /** 双击折叠为小圆点（简化：单击切换展开/圆点） */
    private fun toggleCollapse(v: TextView) {
        if (v.width <= 60) {
            v.text = buildString {
                append("FPS %.0f".format(fps))
                append("\n").append(lastTemp).append("℃")
                append("\n").append(lastFreq).append("MHz")
            }
            v.textSize = 11f
        } else {
            v.text = "X"
            v.textSize = 14f
        }
    }

    private fun startSampling() {
        scope.launch {
            while (scope.isActive) {
                updateMetrics()
                kotlinx.coroutines.delay(sampleMs)
            }
        }
    }

    private suspend fun updateMetrics() {
        // FPS：基于帧间隔估算（简化：固定采样周期内帧计数由 UI 线程回调补充，此处用最近温度/频率）
        val temp = SystemProbe.primaryTemperature()
        lastTemp = temp?.let { "%.1f".format(it) } ?: "--"

        val freq = kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching {
                val base = PathCandidates.cpuFreqBaseDirs.first()
                val f = java.io.File(base, "scaling_cur_freq")
                if (f.exists()) f.readText().trim().toLongOrNull()?.div(1000) else null
            }.getOrNull()
        }
        lastFreq = freq?.toString() ?: "--"

        val mem = runCatching {
            val mi = android.app.ActivityManager.MemoryInfo()
            (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(mi)
            ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt()
        }.getOrNull()
        lastMem = mem?.let { "$it%" } ?: "--"

        mainHandler.post {
            val v = overlayView as? TextView ?: return@post
            if (v.width > 60) {
                v.text = buildString {
                    append("FPS %.0f".format(fps))
                    append("\n").append(lastTemp).append("℃ · ").append(lastMem)
                    append("\n").append(lastFreq).append(" MHz")
                }
            }
        }
    }
}
