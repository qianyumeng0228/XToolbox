package com.xtoolbox.app.core.capability

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.shell.RootClient
import com.xtoolbox.app.core.shell.ShizukuClient
import com.xtoolbox.app.core.shell.SystemProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 系统能力探测器：把「设备当前真实可用能力」汇总为 CapabilityReport 列表。
 *
 * 职责（技术规范 §3.1-1 能力协商层）：
 *  1. 每个探测项先确认「能不能执行」，再让 UI 渲染可用态，而不是执行后才报错；
 *  2. 权限缺口、厂商限制、Android 版本限制都以明确原因落入 report.reason；
 *  3. 所有 I/O 走 Dispatchers.IO，禁止在调用线程同步 IPC / 文件扫描。
 *
 * 危险等级（L0-L3）在 CapabilityReport.dangerLevel 标注；本类只做只读探测（L0）。
 */
class SystemCapabilityProbe(
    private val context: Context,
    private val shizukuClient: ShizukuClient,
    private val rootClient: RootClient,
    private val deviceOwnerActive: suspend () -> Boolean,
) {

    /** 探测全部能力，返回报告列表（并发执行，全部失败不抛出） */
    suspend fun probeAll(): List<CapabilityReport> = withContext(Dispatchers.IO) {
        val shizuku = shizukuClient.isReady()
        val root = rootClient.isRoot()
        val doActive = deviceOwnerActive()
        val maxLevel = when {
            root -> PrivilegeLevel.ROOT
            doActive -> PrivilegeLevel.DEVICE_OWNER
            shizuku -> PrivilegeLevel.SHIZUKU
            else -> PrivilegeLevel.NORMAL
        }

        listOf(
            probeShizuku(shizuku),
            probeRoot(root),
            probeDeviceOwner(doActive),
            probeTemperature(),
            probeCpuStats(),
            probeAdbWireless(shizuku),
            probeGfxStats(shizuku),
            probeRefreshRate(),
            probeAppOpsWrite(shizuku, maxLevel),
            probeOverlay(),
            probeUsageStats(),
            probePackageQuery(),
            probeTerminal(shizuku),
        )
    }

    // ============ 权限底座 ============

    private fun probeShizuku(ready: Boolean): CapabilityReport {
        val check = CapabilityCheck("ShizukuX 服务与授权", ready, if (ready) "binder 已连接且已授权" else "未连接或未授权")
        return CapabilityReport(
            capabilityId = "shizuku_service",
            title = "ShizukuX 服务",
            status = if (ready) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (ready) "可执行 shell 级操作" else "需在 ShizukuX 应用中启动并授权",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.SHIZUKU,
        )
    }

    private fun probeRoot(ready: Boolean): CapabilityReport {
        val check = CapabilityCheck("Root shell", ready, if (ready) "libsu 或 ShizukuX Root 会话可用" else "当前无 Root 能力")
        return CapabilityReport(
            capabilityId = "root_shell",
            title = "Root 权限",
            status = if (ready) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (ready) "可执行内核调校 / 分区 / remount" else "内核调校等深度功能不可用",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.ROOT,
        )
    }

    private fun probeDeviceOwner(active: Boolean): CapabilityReport {
        val check = CapabilityCheck("设备所有者", active, if (active) "本应用为设备所有者（自置或 Dhizuku 代理）" else "未激活")
        return CapabilityReport(
            capabilityId = "device_owner",
            title = "设备所有者",
            status = if (active) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (active) "支持静默安装 / 应用隐藏 / 设备策略" else "需通过 adb 或 Dhizuku 激活",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.DEVICE_OWNER,
        )
    }

    // ============ 系统信息只读 ============

    private fun probeTemperature(): CapabilityReport {
        val direct = SystemProbe.readTemperatures()
        val primary = SystemProbe.primaryTemperatureFromZones(direct)
        val check = CapabilityCheck(
            "温度传感器读取",
            primary != null,
            primary?.let { "代表温度 %.1f°C（%d 个 zone）".format(it, direct.size) } ?: "未读取到可用的 thermal_zone 温度",
        )
        return CapabilityReport(
            capabilityId = "temperature_read",
            title = "温度监测",
            status = if (primary != null) CapabilityStatus.SUPPORTED else CapabilityStatus.PARTIAL,
            reason = if (primary != null) "可直读电池/CPU 温度" else "直读被限制，需 ShizukuXX shell 兜底（仅部分 MIUI）",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    private fun probeCpuStats(): CapabilityReport {
        val sample = SystemProbe.readCpuSample()
        val check = CapabilityCheck("CPU 统计读取", sample != null, sample?.let { "可读 /proc/stat 采样" } ?: "直读被限制")
        return CapabilityReport(
            capabilityId = "cpu_stats_read",
            title = "CPU 占用监测",
            status = if (sample != null) CapabilityStatus.SUPPORTED else CapabilityStatus.PARTIAL,
            reason = if (sample != null) "可直读 CPU 占用" else "直读被限制，需 ShizukuXX shell 兜底（部分 MIUI）",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    private suspend fun probeAdbWireless(shizukuReady: Boolean): CapabilityReport {
        val listening = SystemProbe.isAdbWirelessListening()
        val enabled = if (shizukuReady) SystemProbe.adbWifiEnabled() else null
        val checks = listOf(
            CapabilityCheck("5555 端口监听", listening, if (listening) "无线调试端口在监听" else "端口未监听"),
            CapabilityCheck("adb_wifi_enabled 读取", enabled != null, enabled?.let { "开关值 = $it" } ?: "需 ShizukuX 读取"),
        )
        val supported = listening && (enabled == true)
        val reason = when {
            supported -> "无线调试已开启，可用电脑 adb connect 接入"
            listening && enabled == false -> "端口在监听但开关关闭，请在开发者选项开启"
            !listening && enabled == true -> "开关已开但端口未监听（可能刚开启，稍候重试）"
            else -> "无线调试未开启，或需 ShizukuX 读取开关"
        }
        return CapabilityReport(
            capabilityId = "adb_wireless",
            title = "无线调试",
            status = if (supported) CapabilityStatus.SUPPORTED else if (listening || enabled == true) CapabilityStatus.PARTIAL else CapabilityStatus.UNSUPPORTED,
            reason = reason,
            checks = checks,
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    private suspend fun probeGfxStats(shizukuReady: Boolean): CapabilityReport {
        val packageName = if (shizukuReady) SystemProbe.foregroundPackage(shizukuClient) else null
        val stats = if (shizukuReady && packageName != null) {
            SystemProbe.gfxFrameStats(shizukuClient, packageName)
        } else null
        val checks = listOf(
            CapabilityCheck("ShizukuX shell", shizukuReady, if (shizukuReady) "可用" else "不可用"),
            CapabilityCheck("前台应用识别", packageName != null, packageName ?: "未取到前台应用"),
            CapabilityCheck("帧统计采样", stats != null, stats?.let { "Total=${it.totalFrames} Janky=${it.jankyFrames}" } ?: "未取到"),
        )
        val supported = stats != null
        return CapabilityReport(
            capabilityId = "gfx_stats",
            title = "前台帧率统计",
            status = if (supported) CapabilityStatus.SUPPORTED else if (shizukuReady) CapabilityStatus.PARTIAL else CapabilityStatus.UNSUPPORTED,
            reason = if (supported) "可实时读取前台应用渲染帧率与掉帧" else if (shizukuReady) "前台应用不可识别或 gfxinfo 不可读" else "需 ShizukuXX 授权",
            checks = checks,
            minPrivilege = PrivilegeLevel.SHIZUKU,
        )
    }

    private fun probeRefreshRate(): CapabilityReport {
        val rate = SystemProbe.screenRefreshRate(context)
        val check = CapabilityCheck("刷新率读取", rate != null, rate?.let { "当前 $it Hz" } ?: "无法读取")
        return CapabilityReport(
            capabilityId = "refresh_rate",
            title = "刷新率监测",
            status = if (rate != null) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (rate != null) "可显示当前屏幕刷新率" else "设备未暴露刷新率",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    // ============ 写操作类 ============

    private suspend fun probeAppOpsWrite(shizukuReady: Boolean, maxLevel: PrivilegeLevel): CapabilityReport {
        val check = CapabilityCheck(
            "pm appops 写入",
            shizukuReady,
            if (shizukuReady) "可经 ShizukuX 执行 pm appops" else "需 ShizukuXX 授权",
        )
        // Android 13+ RESTRICTED_APP_OPS 无法经 shell 写入：如实标注 PARTIAL（技术规范 §3.3 禁止假值）
        val restricted = Build.VERSION.SDK_INT >= 33
        val supported = shizukuReady && !restricted
        return CapabilityReport(
            capabilityId = "app_ops_write",
            title = "AppOps 批量权限",
            status = if (supported) CapabilityStatus.SUPPORTED else if (shizukuReady) CapabilityStatus.PARTIAL else CapabilityStatus.UNSUPPORTED,
            reason = when {
                !shizukuReady -> "需 ShizukuXX 授权"
                restricted -> "Android 13+ RESTRICTED_APP_OPS 无法经 shell 写入，仅可读（部分受限）"
                else -> "可批量读写 AppOps"
            },
            checks = listOf(check, CapabilityCheck("Android 版本", !restricted, if (restricted) "API ${Build.VERSION.SDK_INT}（受限）" else "API ${Build.VERSION.SDK_INT}")),
            minPrivilege = PrivilegeLevel.SHIZUKU,
        )
    }

    private fun probeOverlay(): CapabilityReport {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            @Suppress("DEPRECATION")
            true
        }
        val check = CapabilityCheck("悬浮窗权限", granted, if (granted) "已授予" else "未授予（可在系统设置开启）")
        return CapabilityReport(
            capabilityId = "overlay_window",
            title = "悬浮窗",
            status = if (granted) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (granted) "支持全局 FPS / 监控悬浮窗" else "需在系统设置授予悬浮窗权限",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    private fun probeUsageStats(): CapabilityReport {
        val granted = runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        val check = CapabilityCheck("使用统计权限", granted, if (granted) "已授予" else "需在系统设置开启使用情况访问")
        return CapabilityReport(
            capabilityId = "usage_stats",
            title = "应用使用统计",
            status = if (granted) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (granted) "支持使用时长 / 频率统计" else "需授予使用情况访问权限",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    private fun probePackageQuery(): CapabilityReport {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.QUERY_ALL_PACKAGES) ==
            PackageManager.PERMISSION_GRANTED
        val check = CapabilityCheck("应用列表", granted, if (granted) "可枚举全部应用" else "仅可见部分应用")
        return CapabilityReport(
            capabilityId = "package_query",
            title = "应用管理",
            status = if (granted) CapabilityStatus.SUPPORTED else CapabilityStatus.PARTIAL,
            reason = if (granted) "可全量枚举应用包" else "QUERY_ALL_PACKAGES 未授予，仅可见部分应用",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.NORMAL,
        )
    }

    private fun probeTerminal(shizukuReady: Boolean): CapabilityReport {
        val check = CapabilityCheck("持久 shell 会话", shizukuReady, if (shizukuReady) "可打开交互式 shell" else "需 ShizukuXX 授权")
        return CapabilityReport(
            capabilityId = "terminal_session",
            title = "终端会话",
            status = if (shizukuReady) CapabilityStatus.SUPPORTED else CapabilityStatus.UNSUPPORTED,
            reason = if (shizukuReady) "支持流式终端与脚本执行" else "需 ShizukuXX 授权",
            checks = listOf(check),
            minPrivilege = PrivilegeLevel.SHIZUKU,
        )
    }
}
