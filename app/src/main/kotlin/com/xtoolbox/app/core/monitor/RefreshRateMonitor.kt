package com.xtoolbox.app.core.monitor

import android.os.SystemClock
import android.view.Choreographer
import java.util.ArrayDeque

/**
 * 实时屏幕刷新率监测：通过 Choreographer 的 vsync 时间戳测量真实刷新周期。
 *
 * 比 Display.getRefreshRate()（当前显示模式档位，60/90/120Hz 恒定）更实时：
 * LTPO / 自适应刷新率屏幕上，vsync 间隔会随内容负载动态变化
 * （静止 30Hz ↔ 滑动 120Hz），本监测直接反映「屏幕此刻实际刷新率」。
 * 需在主线程 start()（Choreographer 回调在主线程投递）；stop() 释放回调。
 */
object RefreshRateMonitor {

    @Volatile
    private var currentHz: Float? = null

    private val samples = ArrayDeque<Long>()
    private var choreographer: Choreographer? = null
    private var frameCallback: Choreographer.FrameCallback? = null

    @Volatile
    private var running = false

    /** 最近一次实测实时刷新率（Hz）；尚无样本时为 null */
    fun currentHz(): Float? = currentHz

    fun start() {
        if (running) return
        running = true
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!running) return
                synchronized(this) {
                    samples.addLast(frameTimeNanos)
                    while (samples.size > 6) samples.removeFirst()
                    if (samples.size >= 2) {
                        val dtNs = samples.last() - samples.first()
                        val intervalMs = dtNs.toDouble() / 1_000_000.0 / (samples.size - 1)
                        // 有效 vsync 周期约 1~100ms（即 10Hz~1000Hz），过滤异常
                        if (intervalMs in 1.0..100.0) {
                            currentHz = (1000.0 / intervalMs).toFloat()
                        }
                    }
                }
                choreographer?.postFrameCallback(this)
            }
        }
        frameCallback = cb
        choreographer = Choreographer.getInstance()
        choreographer?.postFrameCallback(cb)
    }

    fun stop() {
        running = false
        frameCallback?.let { choreographer?.removeFrameCallback(it) }
        frameCallback = null
        choreographer = null
        samples.clear()
    }
}
