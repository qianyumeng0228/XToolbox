package com.xtoolbox.app.core.shell

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.NetworkInterface

/**
 * 系统探测：温度（thermal_zone）、CPU 占用（/proc/stat）、无线调试状态。
 *
 * 温度 / CPU / 5555 端口监听均可由普通应用直接读取（world-readable sysfs/proc），
 * 无线调试的开关值（adb_wifi_enabled）需要 shell 权限，经 Shizuku 读取。
 */
object SystemProbe {

    data class ThermalZone(val name: String, val tempC: Double)

    /** 读取全部可读的温度传感器（摄氏度）。MIUI 上 canRead() 可能误报 false，直接 try-read。 */
    fun readTemperatures(): List<ThermalZone> = runCatching {
        val base = File("/sys/class/thermal")
        base.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.mapNotNull { zone ->
            val type = runCatching { File(zone, "type").readText().trim() }.getOrNull().orEmpty()
            val temp = runCatching { File(zone, "temp").readText().trim().toDoubleOrNull() }.getOrNull()
            if (temp == null) null else ThermalZone(type, temp / 1000.0)
        } ?: emptyList()
    }.getOrDefault(emptyList())

    /** 取最具代表性的电池/CPU 温度，找不到返回 null */
    fun primaryTemperature(): Double? = primaryTemperatureFromZones(readTemperatures())

    /** 从传感器列表里挑代表温度（battery/cpu/soc 优先，否则取最低值兜底） */
    fun primaryTemperatureFromZones(zones: List<ThermalZone>): Double? {
        if (zones.isEmpty()) return null
        val priority = listOf("battery", "cpu", "soc", "tsens", "back", "quiet", "skin")
        return priority.mapNotNull { keyword ->
            zones.firstOrNull { it.name.contains(keyword, ignoreCase = true) }?.tempC
        }.firstOrNull() ?: zones.minByOrNull { it.tempC }?.tempC
    }

    /**
     * 温度读取：优先直读 sysfs；被 SELinux 拦截（部分 MIUI）时，
     * 若 Shizuku 可用则走 shell `cat` 兜底。
     */
    suspend fun readTemperaturesWithFallback(shizuku: ShizukuClient): List<ThermalZone> {
        val direct = readTemperatures()
        if (direct.isNotEmpty()) return direct
        val cmd = "for z in /sys/class/thermal/thermal_zone*; do " +
            "t=\$(cat \$z/type 2>/dev/null); v=\$(cat \$z/temp 2>/dev/null); " +
            "[ -n \"\$t\" ] && [ -n \"\$v\" ] && echo \"\$t \$v\"; done"
        val res = shizuku.exec(com.xtoolbox.app.core.privilege.ShellCommand(cmd))
        if (!res.isSuccess) return emptyList()
        return res.stdout.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) return@mapNotNull null
            val temp = parts.last().toDoubleOrNull() ?: return@mapNotNull null
            ThermalZone(parts.dropLast(1).joinToString(" "), temp / 1000.0)
        }.toList()
    }

    /** CPU 总占用（0-100），传入上一次的采样点做差分 */
    data class CpuSample(val total: Long, val idle: Long)

    fun readCpuSample(): CpuSample? = runCatching {
        parseCpuStat(File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") })
    }.getOrNull()

    /** 部分 MIUI 禁止应用直读 /proc/stat，Shizuku shell 兜底 */
    suspend fun readCpuSampleWithFallback(shizuku: ShizukuClient): CpuSample? {
        val direct = readCpuSample()
        if (direct != null) return direct
        val res = shizuku.exec(com.xtoolbox.app.core.privilege.ShellCommand("cat /proc/stat"))
        if (!res.isSuccess) return null
        return runCatching {
            parseCpuStat(res.stdout.lineSequence().firstOrNull { it.startsWith("cpu ") })
        }.getOrNull()
    }

    private fun parseCpuStat(line: String?): CpuSample? {
        if (line == null) return null
        val parts = line.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (parts.size < 4) return null
        val idle = parts[3] + (parts.getOrNull(4) ?: 0L) // idle + iowait
        return CpuSample(total = parts.sum(), idle = idle)
    }

    fun cpuUsagePercent(prev: CpuSample?, now: CpuSample): Double? {
        if (prev == null) return null
        val dt = now.total - prev.total
        if (dt <= 0) return null
        val di = now.idle - prev.idle
        return ((dt - di).toDouble() / dt * 100).coerceIn(0.0, 100.0)
    }

    /** 无线调试（5555 端口）是否在监听 —— 读 /proc/net/tcp，普通应用可读 */
    fun isAdbWirelessListening(): Boolean = runCatching {
        File("/proc/net/tcp").readLines().drop(1).any { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 4) return@any false
            // 本地地址 hex: 0100007F:1B15，1B15 == 5555
            val local = parts[1]
            val portHex = local.substringAfter(':', "").lowercase()
            val state = parts[3]
            portHex == "1b15" && state == "0A" // 0A = LISTEN
        }
    }.getOrDefault(false)

    /**
     * 无线调试开关值（adb_wifi_enabled）。
     * 走 ShizukuXAPI.Settings（ShizukuX 增强 API，内部 sh -c 经 Shizuku 执行）；
     * 仅当服务端确认为 ShizukuX 时才读取（原版 Shizuku / 魔改分支返回 null）。
     */
    suspend fun adbWifiEnabled(): Boolean? = withContext(Dispatchers.IO) {
        if (!rikka.shizuku.ShizukuXAPI.isEnhancedApiSupported()) return@withContext null
        val v = runCatching {
            rikka.shizuku.ShizukuXAPI.Settings.getGlobal("adb_wifi_enabled").trim()
        }.getOrNull()?.trim()
        when (v) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }

    /** 本机 WLAN IP（用于告知用户在电脑上 adb connect 的地址） */
    fun localIpAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { !it.isLoopback && it.isUp && it.name.startsWith("wlan") }
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { !it.isLoopbackAddress && it is java.net.Inet4Address }
            ?.hostAddress
    }.getOrNull()

    // ========== P2：全局帧率（前台应用 gfxinfo，Shizuku shell） ==========

    /**
     * 当前屏幕刷新率（Hz）。
     * API 30+ 尝试反射 WindowManager.getCurrentFrameRate()（@TestApi，公共 SDK 无 stub；
     * 若能调用则返回实时渲染帧率，LTPO 变频时变化）；失败回退 Display 模式档位。
     * 注意：MIUI 上 Choreographer vsync 恒 120Hz、变频发生在驱动层（ddic），
     * app 侧无法直接测到面板瞬时频率，实时数字以「前台应用实测渲染帧率」为准（见 MonitorViewModel）。
     */
    fun screenRefreshRate(context: Context): Float? = runCatching {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
        val viaApi = if (android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val m = android.view.WindowManager::class.java.getMethod("getCurrentFrameRate")
                m.invoke(wm) as Float
            }.getOrNull()
        } else null
        viaApi ?: @Suppress("DEPRECATION")
        wm.defaultDisplay.refreshRate
    }.getOrNull()

    data class GfxFrameStats(val totalFrames: Long, val jankyFrames: Long, val jankyPct: Double)

    /**
     * 当前前台应用包名（dumpsys window，shell 可读）。
     * 返回 null 表示未取到（无焦点窗口 / 命令失败）。
     */
    suspend fun foregroundPackage(shizukuClient: ShizukuClient): String? = withContext(Dispatchers.IO) {
        val res = shizukuClient.exec(com.xtoolbox.app.core.privilege.ShellCommand("dumpsys window"))
        if (!res.isSuccess) return@withContext null
        Regex("mCurrentFocus=.*?\\s([\\w.]+)/").find(res.stdout)?.groupValues?.get(1)
    }

    /**
     * 前台应用帧统计（dumpsys gfxinfo <pkg>，shell 可读，无需 root）。
     * MIUI 的 SurfaceFlinger TimeStats 未启用（tracked layers=0），
     * 全局帧率以「当前前台应用渲染帧」为代理指标，与常见性能悬浮窗口径一致。
     */
    suspend fun gfxFrameStats(shizukuClient: ShizukuClient, packageName: String): GfxFrameStats? =
        withContext(Dispatchers.IO) {
            val res = shizukuClient.exec(com.xtoolbox.app.core.privilege.ShellCommand("dumpsys gfxinfo $packageName"))
            if (!res.isSuccess) return@withContext null
            val total = Regex("Total frames rendered: (\\d+)").find(res.stdout)?.groupValues?.get(1)?.toLongOrNull()
                ?: return@withContext null
            val janky = Regex("Janky frames: (\\d+)").find(res.stdout)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val pct = if (total > 0) janky.toDouble() / total * 100 else 0.0
            GfxFrameStats(total, janky, pct)
        }
}
