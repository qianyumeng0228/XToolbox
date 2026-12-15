package com.xtoolbox.app.core.device

import android.os.Build

/**
 * 只读设备画像（技术规范 §6.7 DeviceProfile）。
 * 提供 SoC / 内核 / SDK / 厂商特征，供各模块分支判断；本对象不持有任何系统路径。
 */
object DeviceProfile {

    /** SoC 代号（socinfo / ro.soc.model 由各后端探测填充，此处为快速识别） */
    val socModel: String get() = Build.SOC_MODEL.takeIf { it.isNotBlank() } ?: Build.HARDWARE

    /** 内核版本（uname -r 经后端获取，UI 层展示用） */
    var kernelVersion: String = "未知"
        internal set

    /** 厂商（MIUI / ColorOS / Flyme 等特判） */
    val manufacturer: String get() = Build.MANUFACTURER
    val isXiaomi: Boolean get() = manufacturer.equals("xiaomi", ignoreCase = true)
    val isQualcomm: Boolean get() = Build.SOC_MANUFACTURER.equals("qualcomm", ignoreCase = true)
    val isMediaTek: Boolean get() = Build.SOC_MANUFACTURER.equals("mediatek", ignoreCase = true)

    /** SDK 分支帮助函数 */
    val sdkInt: Int get() = Build.VERSION.SDK_INT

    /** 展示用机型名 */
    val deviceLabel: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL}".ifBlank { Build.DEVICE }
}

/**
 * 候选路径集中定义（技术规范 §6.1-2 禁止散落 /sys、/proc 字面量；§6.2-2 每个功能至少 2 个候选）。
 * 所有内核 / 电源 / 热控节点一律经本对象按厂商 + SDK 过滤取首个可用；
 * 新模块禁止在自身代码中出现节点路径字面量，统一引用本对象。
 */
object PathCandidates {

    /** CPU 调频目录候选（按厂商常见布局；探测时取首个存在者） */
    val cpuFreqBaseDirs: List<String> = listOf(
        "/sys/devices/system/cpu/cpu0/cpufreq",
        "/sys/devices/system/cpu/cpufreq/policy0",
    )

    /** 频点列表（scaling_available_frequencies 优先，fallback 到目录扫描） */
    val freqListFiles: List<String> = listOf(
        "scaling_available_frequencies",
        "stats/time_in_state",
    )

    /** governor 候选文件（优先 scaling_governor，fallback 到 gov 列表） */
    val governorFiles: List<String> = listOf("scaling_governor", "governor")
    val governorListFiles: List<String> = listOf("scaling_available_governors", "available_governors")

    /** 温度节点候选（thermal_zone 目录 + 厂商私有节点） */
    val thermalZoneDirs: List<String> = listOf(
        "/sys/class/thermal/thermal_zone",
        "/sys/devices/virtual/thermal/thermal_zone",
    )

    /** 电池节点候选（厂商差异大，全部探测存在性后取首个） */
    val batteryDirCandidates: List<String> = listOf(
        "/sys/class/power_supply/battery",
        "/sys/class/power_supply/BAT0",
    )

    /** ZRAM 节点候选 */
    val zramDirCandidates: List<String> = listOf(
        "/sys/block/zram0",
        "/sys/block/zram1",
    )

    /** swappiness（内存压力参数）候选 */
    val swappinessFiles: List<String> = listOf("swappiness")
    val vmSwappinessFile: String = "/proc/sys/vm/swappiness"

    /** 充电保护节点（停充 / 限流 / 旁路），不同机型差异极大，逐项探测 */
    val chargeLimitCandidates: List<String> = listOf(
        "batt_slate_mode", "battery_charging_enabled", "charge_control_limit",
        "charging_enabled", "store_mode", "battery_charge_limit",
    )

    /** 旁路供电候选（仅部分硬件） */
    val bypassCandidates: List<String> = listOf("input_suspend", "input_current_limit")

    /** 充电限流候选（mA 级） */
    val chargeCurrentLimitCandidates: List<String> = listOf("charge_control_limit_max", "input_current_max")

    /** hosts 文件（仅读，写入走命令后端） */
    val hostsFile: String = "/etc/hosts"

    // ===== P2 补全：GPU / IO / 温控 / 存储 =====

    /** GPU 频率节点候选（qcom kgsl / 通用 devfreq / mali） */
    val gpuFreqCandidates: List<String> = listOf(
        "/sys/class/kgsl/kgsl-3d0/gpuclk",
        "/sys/class/devfreq/gpu/cur_freq",
        "/sys/class/kgsl/kgsl-3d0/max_gpuclk",
    )

    /** GPU governor 节点候选 */
    val gpuGovernorCandidates: List<String> = listOf(
        "/sys/class/kgsl/kgsl-3d0/devfreq/governor",
        "/sys/class/devfreq/gpu/governor",
    )

    /** GPU 负载节点候选 */
    val gpuLoadCandidates: List<String> = listOf(
        "/sys/class/kgsl/kgsl-3d0/gpubusy",
        "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
        "/sys/class/devfreq/gpu/load",
        "/sys/devices/platform/mtk-mali/gpu_utilization",
    )

    /** IO 调度器节点候选（elevator） */
    val ioSchedulerCandidates: List<String> = listOf(
        "/sys/block/mmcblk0/queue/scheduler",
        "/sys/block/sda/queue/scheduler",
        "/sys/block/ufsblk0/queue/scheduler",
    )

    /** IO readahead 节点候选 */
    val readAheadCandidates: List<String> = listOf(
        "/sys/block/mmcblk0/queue/read_ahead_kb",
        "/sys/block/sda/queue/read_ahead_kb",
    )

    /** 温控 zone 根目录候选（type 文件用于 zone→热源映射，规范 §3.3） */
    val thermalZoneRootCandidates: List<String> = listOf(
        "/sys/class/thermal",
        "/sys/devices/virtual/thermal",
    )

    /** 冷却设备根目录候选（温控抑制阈值 cur_state / max_state） */
    val coolingDeviceRootCandidates: List<String> = listOf(
        "/sys/class/thermal/cooling_device",
        "/sys/devices/virtual/thermal/cooling_device",
    )

    /** 缓存目录候选（清理预览用，只读统计） */
    val cacheDirCandidates: List<String> = listOf(
        "/data/data", "/data/user/0", "/data/user_de/0",
    )
}
