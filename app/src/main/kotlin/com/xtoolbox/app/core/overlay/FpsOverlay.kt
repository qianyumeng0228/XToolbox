package com.xtoolbox.app.core.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.xtoolbox.app.core.monitor.RefreshRateMonitor
import com.xtoolbox.app.core.shell.ShizukuClient
import com.xtoolbox.app.core.shell.SystemProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 全局帧率悬浮窗（P2）：TYPE_APPLICATION_OVERLAY + WindowManager。
 *
 * 每 2 秒经 Shizuku 采集「当前前台应用」的 gfxinfo 增量帧率，
 * 在系统悬浮窗上显示 全局 FPS / Janky / 温度 / 前台应用名。
 * 需要 SYSTEM_ALERT_WINDOW 授权；未授权时 show() 返回 false。
 */
class FpsOverlay private constructor(
    private val context: Context,
    private val shizukuClient: ShizukuClient,
) {

    companion object {
        @Volatile
        private var instance: FpsOverlay? = null

        /** 全局唯一实例：Activity 重建后仍保留 isShowing 状态（悬浮窗窗口跨页面常驻） */
        fun get(context: Context, shizukuClient: ShizukuClient): FpsOverlay =
            instance ?: synchronized(this) {
                instance ?: FpsOverlay(context.applicationContext, shizukuClient).also { instance = it }
            }
    }

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 悬浮窗是否已显示 */
    val isShowing: Boolean get() = view != null

    /**
     * 显示悬浮窗。直接尝试 addView：
     * - AOSP 上未授权会抛 SecurityException（被捕获返回 false）
     * - MIUI 的「显示在其他应用上层」开关不写 appops（Settings.canDrawOverlays 恒 false），
     *   但列表开关打开后 addView 可成功 —— 以 addView 结果为准，两种 ROM 都正确。
     */
    fun show(): Boolean {
        if (view != null) return true

        // MIUI 的「显示在其他应用上层」列表开关只放行 addView、不同步 appops；
        // 而 Android 13+ 按 appop SYSTEM_ALERT_WINDOW 控制 overlay 可见性（mAppOpVisibility）。
        // 经 Shizuku 强制写入 allow，窗口注册后即可见；AOSP 上已是 allow，此调用无害。
        runCatching {
            kotlinx.coroutines.runBlocking {
                shizukuClient.exec(
                    com.xtoolbox.app.core.privilege.ShellCommand(
                        "appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow"
                    )
                )
            }
        }

        val tv = android.widget.TextView(context).apply {
            text = "全局 FPS --\n采样中…"
            textSize = 12f
            setTextColor(0xFFE8F0FF.toInt())
            typeface = Typeface.MONOSPACE
            setBackgroundColor(0xB3000000.toInt())
            setPadding(14, 10, 14, 10)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 200
        }
        try {
            wm.addView(tv, params)
        } catch (e: SecurityException) {
            return false
        } catch (_: Throwable) {
            return false
        }
        view = tv
        RefreshRateMonitor.start()
        startTicker(tv)
        return true
    }

    /** 隐藏悬浮窗并停止采集 */
    fun hide() {
        job?.cancel()
        job = null
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        RefreshRateMonitor.stop()
    }

    private fun startTicker(tv: android.widget.TextView) {
        job = scope.launch {
            var prev: SystemProbe.GfxFrameStats? = null
            var prevPkg: String? = null
            var prevTime = 0L
            val recentFps = ArrayDeque<Double>()
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val result = runCatching {
                    val pkg = SystemProbe.foregroundPackage(shizukuClient)
                    if (pkg == null) null
                    else SystemProbe.gfxFrameStats(shizukuClient, pkg)?.let { it to pkg }
                }.getOrNull()

                var fps = 0.0
                var janky = 0.0
                var pkgShown = "…"
                if (result != null) {
                    val (s, pkg) = result
                    pkgShown = pkg
                    janky = s.jankyPct
                    // 前台应用切换或首次采集：重置增量基准，避免跨包计数污染
                    if (prevPkg != pkg || prev == null) {
                        prev = s; prevPkg = pkg; prevTime = now
                    } else if (s.totalFrames >= prev!!.totalFrames && now - prevTime > 300) {
                        val dtSec = (now - prevTime) / 1000.0
                        val fpsRaw = (s.totalFrames - prev!!.totalFrames) / dtSec
                        // 封顶屏幕物理上限 120；明显异常（gfxinfo 跨窗口聚合/reset 多计）时按 0 并重置
                        fps = if (fpsRaw <= 120.0 * 1.2) fpsRaw.coerceIn(0.0, 120.0) else 0.0
                        prev = s; prevTime = now
                    } else {
                        // 计数器回绕等异常：重置基准
                        prev = s; prevTime = now
                    }
                }
                val temp = runCatching { SystemProbe.primaryTemperature() }.getOrNull()
                // 实际刷新率：变频屏 app 侧无面板瞬时频率，用渲染帧率平滑值（最近 3 拍均值），实时变化
                recentFps.addLast(fps)
                while (recentFps.size > 3) recentFps.removeFirst()
                val renderHz = recentFps.average()
                // TextView 只能在创建线程（主线程）操作，post 回主线程；失败轮也刷新（显示 0/保留包名）
                val text = buildString {
                    append(String.format(java.util.Locale.US, "全局 %.0f FPS", fps.coerceIn(0.0, 120.0)))
                    if (renderHz > 0) {
                        append(String.format(java.util.Locale.US, " · %.0fHz", renderHz.coerceIn(0.0, 120.0)))
                    }
                    append('\n')
                    append(String.format(java.util.Locale.US, "Janky %.1f%%", janky))
                    if (temp != null) append(String.format(java.util.Locale.US, " · %.1f°C", temp))
                    append('\n')
                    append(pkgShown.take(22))
                }
                tv.post { tv.text = text }
                delay(1000)
            }
        }
    }
}
