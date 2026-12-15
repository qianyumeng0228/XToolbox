package com.xtoolbox.app.core.mizone

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import com.xtoolbox.app.core.transaction.Outcome

/**
 * MI专区（复刻 MIUI 定制工具「MI专区」）。
 *
 * 实现策略：独立应用（非 Xposed）可落地的部分用 Settings / pm / cmd / setprop 实现；
 * 键名按「候选键探测 + 写入回读验证」处理——同一功能尝试多个厂商键，读到哪个用哪个，
 * 均不存在时返回不支持提示，不硬编无效开关。依赖系统框架 Hook（安装器自定义、劫持设置注入、
 * 主题大法、盘古补丁等）的功能在 UI 层给出环境说明，不在本类中假装实现。
 */
data class MiZoneState(
    val forceFsgNavBar: Boolean?,     // 隐藏小白条（手势提示线）
    val installNonMarket: Boolean?,   // USB 安装提示（允许未知来源安装）
    val analyticsDisabled: Boolean?,  // 干掉 Analytics（应用被停用）
    val volumeSteps: Int?,            // 媒体音量阶数
    val ultraPowerHidden: Boolean?,   // 隐藏极致模式（开发者选项可见）
    val notificationIconCount: Int?,  // 通知栏图标个数
    val clockStyle: Int?,             // 状态栏时钟风格（0 默认 / 1 农历 / 2 星期 / 3 农历星期）
    val memoryExtensionGb: Int?,      // 内存扩展大小（GB，0 = 关闭）
    val oaidEnabled: Boolean?,        // OAID 管理（匿名设备标识开关）
    val darkModeUnlock: Boolean?,     // 深色模式列表解锁
    val peakRate: Float?,             // 屏幕刷新率（峰值 Hz）
    val homeLayout: String?,          // 桌面布局（当前值，如 4x6）
    val homePreload: Boolean?,        // 桌面应用预加载
    val bootAdOff: Boolean?,          // 系统开屏广告（关闭态）
    val miuiVersion: String?,         // 自定义 MIUI 版本（ro.miui.ui.version.name）
    val supportsShell: Boolean,       // 是否具备 ShizukuX shell 能力（决定可操作项）
)

class MiZoneManager(private val router: PrivilegeRouter) {

    suspend fun probe(): MiZoneState {
        val supportsShell = router.detectMaxPrivilege().satisfies(PrivilegeLevel.SHIZUKU)
        return MiZoneState(
            forceFsgNavBar = readBool(Scope.SECURE, listOf("force_fsg_nav_bar")),
            installNonMarket = readBool(Scope.SECURE, listOf("install_non_market_apps")),
            analyticsDisabled = runCatching {
                router.execute(ShellCommand("pm list packages -d | grep -c com.miui.analytics"), PrivilegeLevel.ROOT)
                    .stdout.trim().let { it == "1" }
            }.getOrDefault(false),
            volumeSteps = readInt(Scope.SYSTEM, listOf("volume_steps_music")),
            ultraPowerHidden = readBool(Scope.GLOBAL, listOf("hidden_ultra_power_save_mode")) ?: readBool(Scope.SYSTEM, listOf("ultra_power_save_mode", "miui_ultra_power_save_mode")),
            notificationIconCount = readInt(Scope.SYSTEM, listOf("show_notification_icon_count")) ?: readInt(Scope.GLOBAL, listOf("show_notification_icon_count")),
            clockStyle = readInt(Scope.SYSTEM, listOf("status_bar_clock_style")) ?: readInt(Scope.SYSTEM, listOf("clock_style")),
            memoryExtensionGb = readInt(Scope.GLOBAL, listOf("memory_extension_size", "memc_size")) ?: readInt(Scope.SYSTEM, listOf("memory_extension_size", "memc_size")),
            oaidEnabled = readBool(Scope.SECURE, listOf("oaid_enabled")) ?: readBool(Scope.GLOBAL, listOf("oaid_switch", "miui_oaid")),
            darkModeUnlock = readBool(Scope.SECURE, listOf("dark_mode_list_unlock")) ?: readBool(Scope.GLOBAL, listOf("dark_mode_list_unlock")),
            peakRate = readSetting(Scope.GLOBAL, "peak_refresh_rate")?.toFloatOrNull(),
            homeLayout = readSetting(Scope.SYSTEM, "miui_home_layout") ?: readSetting(Scope.SYSTEM, "cell_layout_size_values"),
            homePreload = readBool(Scope.SYSTEM, listOf("preload_app_switch", "home_preload")) ?: readBool(Scope.GLOBAL, listOf("home_preload")),
            bootAdOff = readBool(Scope.SECURE, listOf("miui_boot_ad", "miui_boot_ad_switch")) ?: readBool(Scope.GLOBAL, listOf("miui_ad_switch")),
            miuiVersion = runCatching {
                router.execute(ShellCommand("getprop ro.miui.ui.version.name"), PrivilegeLevel.ROOT).stdout.trim()
            }.getOrDefault(""),
            supportsShell = supportsShell,
        )
    }

    // ================= 各功能项 =================

    /** 隐藏小白条（手势提示线）：secure force_fsg_nav_bar = 1 隐藏 */
    suspend fun setHiddenGestureBar(enable: Boolean): Outcome =
        writeToggle(Scope.SECURE, "force_fsg_nav_bar", enable, "隐藏小白条")

    /** USB 安装提示：install_non_market_apps = 1 允许未知来源（不再弹提示） */
    suspend fun setUsbInstallPrompt(allow: Boolean): Outcome =
        writeToggle(Scope.SECURE, "install_non_market_apps", allow, "USB 安装提示")

    /** 干掉 Analytics：停用/启用 com.miui.analytics（需 ROOT） */
    suspend fun setAnalytics(disabled: Boolean): Outcome {
        val cmd = if (disabled) "pm disable-user --user 0 com.miui.analytics" else "pm enable com.miui.analytics"
        val res = exec(cmd, PrivilegeLevel.ROOT)
        if (!res.isSuccess) return Outcome.Failure("操作失败：${res.error ?: res.stderr}", rolledBack = false)
        val now = runCatching {
            router.execute(ShellCommand("pm list packages -d | grep -c com.miui.analytics"), PrivilegeLevel.ROOT).stdout.trim() == "1"
        }.getOrDefault(false)
        return if (now == disabled) Outcome.Success(if (disabled) "已停用 MIUI 分析工具" else "已启用 MIUI 分析工具")
        else Outcome.Unverified("回读不一致，可能需重启生效", rolledBack = false)
    }

    /** 媒体音量阶数（AOSP 键 volume_steps_music） */
    suspend fun setVolumeSteps(steps: Int): Outcome {
        if (steps !in 1..100) return Outcome.Rejected("阶数越界：$steps", "OUT_OF_RANGE")
        return writeToggle(Scope.SYSTEM, "volume_steps_music", steps, "媒体音量阶数")
    }

    /** 开启隐藏极致模式（候选键探测后写入） */
    suspend fun setUltraPowerMode(enable: Boolean): Outcome {
        val hit = findKey(Scope.GLOBAL, listOf("hidden_ultra_power_save_mode", "ultra_power_save_mode", "miui_ultra_power_save_mode"))
            ?: findKey(Scope.SYSTEM, listOf("hidden_ultra_power_save_mode", "ultra_power_save_mode", "miui_ultra_power_save_mode"))
            ?: return Outcome.Unverified("此设备未找到极致模式隐藏开关（不同系统版本键名不同）", rolledBack = false)
        return writeToggle(hit.first, hit.second, if (enable) 1 else 0, "隐藏极致模式")
    }

    /** 通知栏图标个数（候选键） */
    suspend fun setNotificationIconCount(n: Int): Outcome {
        if (n !in 0..6) return Outcome.Rejected("个数越界：$n", "OUT_OF_RANGE")
        val hit = findKey(Scope.SYSTEM, listOf("show_notification_icon_count"))
            ?: findKey(Scope.GLOBAL, listOf("show_notification_icon_count"))
            ?: return Outcome.Unverified("此设备未找到通知栏图标个数设置（需 SystemUI 支持）", rolledBack = false)
        return writeToggle(hit.first, hit.second, n, "通知栏图标个数")
    }

    /** 状态栏时钟风格（候选键；0 默认 / 1 农历 / 2 星期 / 3 农历星期） */
    suspend fun setClockStyle(style: Int): Outcome {
        if (style !in 0..3) return Outcome.Rejected("风格越界：$style", "OUT_OF_RANGE")
        val hit = findKey(Scope.SYSTEM, listOf("status_bar_clock_style"))
            ?: findKey(Scope.SYSTEM, listOf("clock_style"))
            ?: return Outcome.Unverified("此设备未找到时钟风格设置（需 SystemUI 支持）", rolledBack = false)
        return writeToggle(hit.first, hit.second, style, "时钟风格")
    }

    /** 内存扩展大小（GB，0 = 关闭；候选键 memory_extension_size / memc_size） */
    suspend fun setMemoryExtension(gb: Int): Outcome {
        if (gb !in 0..16) return Outcome.Rejected("内存扩展大小越界：${gb}GB", "OUT_OF_RANGE")
        val hit = findKey(Scope.GLOBAL, listOf("memory_extension_size", "memc_size"))
            ?: findKey(Scope.SYSTEM, listOf("memory_extension_size", "memc_size"))
            ?: return Outcome.Unverified("此设备未找到内存扩展设置（需 HyperOS 内存扩展支持）", rolledBack = false)
        return writeToggle(hit.first, hit.second, gb, "内存扩展大小")
    }

    /** OAID 管理（候选键；部分系统在设置页管理） */
    suspend fun setOaid(enable: Boolean): Outcome {
        val hit = findKey(Scope.SECURE, listOf("oaid_enabled"))
            ?: findKey(Scope.GLOBAL, listOf("oaid_switch", "miui_oaid"))
            ?: return Outcome.Unverified("此设备未找到 OAID 开关（可在 设置-隐私保护-广告与隐私 中管理）", rolledBack = false)
        return writeToggle(hit.first, hit.second, if (enable) 1 else 0, "OAID 管理")
    }

    /** 深色模式列表设置解锁（候选键） */
    suspend fun setDarkModeUnlock(enable: Boolean): Outcome {
        val hit = findKey(Scope.SECURE, listOf("dark_mode_list_unlock"))
            ?: findKey(Scope.GLOBAL, listOf("dark_mode_list_unlock"))
            ?: return Outcome.Unverified("此设备未找到深色模式列表解锁键（需系统支持）", rolledBack = false)
        return writeToggle(hit.first, hit.second, if (enable) 1 else 0, "深色模式解锁")
    }

    /** 屏幕刷新率（接管峰值，60/90/120/144；0 = 还原默认） */
    suspend fun setPeakRate(hz: Float): Outcome {
        val backup = readSetting(Scope.GLOBAL, "peak_refresh_rate") ?: ""
        val r1 = exec("settings put global peak_refresh_rate $hz", PrivilegeLevel.SHIZUKU)
        val r2 = exec("settings put global min_refresh_rate $hz", PrivilegeLevel.SHIZUKU)
        if (!r1.isSuccess || !r2.isSuccess) return Outcome.Failure("写入失败：${r1.error ?: r2.error}", rolledBack = false)
        val now = readSetting(Scope.GLOBAL, "peak_refresh_rate")
        return if (now == hz.toString()) Outcome.Success("屏幕刷新率已接管为 ${hz}Hz")
        else {
            if (backup.isNotBlank()) {
                exec("settings put global peak_refresh_rate $backup", PrivilegeLevel.SHIZUKU)
                exec("settings put global min_refresh_rate $backup", PrivilegeLevel.SHIZUKU)
            }
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 还原默认刷新率 */
    suspend fun restoreRefreshRate(): Outcome {
        val r1 = exec("settings delete global peak_refresh_rate", PrivilegeLevel.SHIZUKU)
        val r2 = exec("settings delete global min_refresh_rate", PrivilegeLevel.SHIZUKU)
        return if (r1.isSuccess && r2.isSuccess) Outcome.Success("已还原系统默认刷新率")
        else Outcome.Failure("还原失败", rolledBack = false)
    }

    /** 桌面布局（候选键；HyperOS 部分版本经 MiuiHome 私有键） */
    suspend fun setHomeLayout(cols: Int, rows: Int): Outcome {
        if (cols !in 3..7 || rows !in 9 downTo 3) return Outcome.Rejected("布局越界：${cols}x$rows（支持 3x9-7x9）", "OUT_OF_RANGE")
        val hit = findKey(Scope.SYSTEM, listOf("miui_home_layout"))
            ?: findKey(Scope.SYSTEM, listOf("cell_layout_size_values"))
            ?: return Outcome.Unverified("此设备未找到桌面布局键（MiuiHome 私有设置，不同版本键名不同）", rolledBack = false)
        return writeToggle(hit.first, hit.second, "${cols}x$rows", "桌面布局")
    }

    /** 桌面应用预加载（候选键） */
    suspend fun setHomePreload(enable: Boolean): Outcome {
        val hit = findKey(Scope.SYSTEM, listOf("preload_app_switch", "home_preload"))
            ?: findKey(Scope.GLOBAL, listOf("home_preload"))
            ?: return Outcome.Unverified("此设备未找到桌面预加载开关（需 MiuiHome 支持）", rolledBack = false)
        return writeToggle(hit.first, hit.second, if (enable) 1 else 0, "桌面应用预加载")
    }

    /** 系统开屏广告（候选键；MIUI 部分版本在设置内管理） */
    suspend fun setBootAd(off: Boolean): Outcome {
        val hit = findKey(Scope.SECURE, listOf("miui_boot_ad", "miui_boot_ad_switch"))
            ?: findKey(Scope.GLOBAL, listOf("miui_ad_switch"))
            ?: return Outcome.Unverified("此设备未找到系统开屏广告开关（可在 设置-系统广告 中关闭）", rolledBack = false)
        return writeToggle(hit.first, hit.second, if (off) 0 else 1, "系统开屏广告")
    }

    /** 自定义 MIUI 版本号（root setprop，重启失效，演示性） */
    suspend fun setMiuiVersion(name: String): Outcome {
        if (name.isBlank()) return Outcome.Rejected("版本号不能为空", "EMPTY")
        val res = exec("setprop ro.miui.ui.version.name \"$name\"", PrivilegeLevel.ROOT)
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error ?: res.stderr}（需 ROOT）", rolledBack = false)
        val now = runCatching { exec("getprop ro.miui.ui.version.name", PrivilegeLevel.ROOT).stdout.trim() }.getOrDefault("")
        return if (now == name) Outcome.Success("自定义 MIUI 版本已设为 $name（重启后失效）")
        else Outcome.Unverified("回读不一致（$now），可能被系统只读属性保护", rolledBack = false)
    }

    /** 可找回的预装系统包：已卸载（-u 含未安装）与当前已装系统包做差集 */
    suspend fun restorableSystemPackages(): List<Pair<String, String>> {
        val all = exec("pm list packages -s -u | sed 's/package://' | sort -u", PrivilegeLevel.ROOT).stdout
        val installed = exec("pm list packages -s | sed 's/package://' | sort -u", PrivilegeLevel.ROOT).stdout
        val allSet = all.lineSequence().filter { it.isNotBlank() }.toSet()
        val installedSet = installed.lineSequence().filter { it.isNotBlank() }.toSet()
        return (allSet - installedSet).map { pkg ->
            val label = runCatching {
                exec("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER $pkg", PrivilegeLevel.ROOT)
                    .stdout.trim().lineSequence().lastOrNull { it.startsWith("$pkg/") }
            }.getOrNull()
            pkg to (label?.substringAfter("/") ?: pkg)
        }.sortedBy { it.first }
    }

    /** 找回单个预装包（pm install-existing） */
    suspend fun restorePackage(pkg: String): Outcome {
        val res = exec("pm install-existing --user 0 $pkg", PrivilegeLevel.ROOT)
        return if (res.isSuccess && res.stderr.contains("Success")) Outcome.Success("已找回 $pkg")
        else Outcome.Failure("找回失败：${res.stderr.ifBlank { res.error ?: "未知错误" }}", rolledBack = false)
    }

    // ================= 工具 =================

    private object Scope {
        const val GLOBAL = "global"
        const val SYSTEM = "system"
        const val SECURE = "secure"
    }

    private suspend fun exec(cmd: String, level: PrivilegeLevel): ShellResult =
        router.execute(ShellCommand(cmd), level)

    private suspend fun readSetting(scope: String, key: String): String? {
        val res = exec("settings get $scope $key", PrivilegeLevel.SHIZUKU)
        if (!res.isSuccess) return null
        val v = res.stdout.trim()
        return v.takeUnless { it == "null" || it.isEmpty() || it == "null\n" }
    }

    /** 按候选键顺序探测，返回第一个存在的 (scope, key, value) */
    private suspend fun findKey(scope: String, keys: List<String>): Triple<String, String, String>? {
        for (k in keys) {
            val v = readSetting(scope, k)
            if (v != null) return Triple(scope, k, v)
        }
        return null
    }

    private suspend fun readBool(scope: String, keys: List<String>): Boolean? =
        findKey(scope, keys)?.third?.toIntOrNull()?.let { it != 0 }

    private suspend fun readInt(scope: String, keys: List<String>): Int? =
        findKey(scope, keys)?.third?.toIntOrNull()

    private suspend fun writeToggle(scope: String, key: String, value: Any, label: String): Outcome {
        val res = exec("settings put $scope $key $value", PrivilegeLevel.SHIZUKU)
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error ?: res.stderr}", rolledBack = false)
        val now = readSetting(scope, key)
        return if (now == value.toString()) Outcome.Success("$label 已生效")
        else Outcome.Unverified("写入后回读不一致（$now），可能需重启生效", rolledBack = false)
    }
}
