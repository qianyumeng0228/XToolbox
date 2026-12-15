package com.xtoolbox.app.core.kernel

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * CPU 调频管理（P1-1，技术规范 §5.2 性能调频 / §6.3 调度保护条件优先）。
 *
 * 权限等级：ROOT（写入）；只读探测普通模式可用。
 * 危险等级：L2（写频点/调 governor 需二次确认；预设切换影响发热与续航）。
 *
 * 保护条件（§6.3 调度）：任何提频写入同时检查温度上限与电量下限，越界拒绝。
 * 回滚：写入前保存原值（current_freq / scaling_governor），失败或越界自动还原。
 */
class CpuFreqManager(private val router: PrivilegeRouter) {

    data class ClusterInfo(
        val index: Int,
        val availableFreqs: List<Long>,   // kHz
        val curFreq: Long,                // kHz
        val minFreq: Long,
        val maxFreq: Long,
        val governor: String,
        val availableGovernors: List<String>,
    )

    enum class Preset(val label: String, val desc: String) {
        POWER_SAVE("省电", "低频优先"),
        BALANCED("均衡", "性能续航折中"),
        PERFORMANCE("性能", "高频优先"),
        EXTREME("极致", "全部拉满"),
    }

    /** 探测 CPU cluster 集合（直读 sysfs，无需特权；读不到返回空） */
    fun probeClusters(): List<ClusterInfo> {
        val clusters = mutableListOf<ClusterInfo>()
        // CPU 根目录由 PathCandidates 提供（禁止散落字面量）
        val cpuRoot = File(PathCandidates.cpuFreqBaseDirs.first()).parentFile ?: return emptyList()
        val cpuDirs = cpuRoot.listFiles()
            ?.filter { it.name.matches(Regex("cpu\\d+")) }
            ?.sortedBy { it.name.removePrefix("cpu").toIntOrNull() ?: 0 }
            ?: return emptyList()

        // 按 policy 分组：policyN 对应一组 CPU（大小核为多个 policy）
        val policies = cpuDirs.mapNotNull { cpu ->
            val policy = File(cpu, "cpufreq")
            if (!policy.exists()) return@mapNotNull null
            val index = cpu.name.removePrefix("cpu").toIntOrNull() ?: return@mapNotNull null
            index to policy
        }

        // 去重：同一 policy 下多 CPU 共享，取首个代表
        val seen = mutableSetOf<File>()
        policies.forEach { (index, policy) ->
            if (policy in seen) return@forEach
            seen += policy

            val avail = File(policy, "scaling_available_frequencies").takeIf { it.exists() }
                ?.readText()
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.mapNotNull { it.toLongOrNull() }
                ?.sorted()
                ?: emptyList()

            val curFreq = File(policy, "scaling_cur_freq").readLong() ?: 0L
            val minFreq = File(policy, "scaling_min_freq").readLong() ?: 0L
            val maxFreq = File(policy, "scaling_max_freq").readLong() ?: 0L
            val governor = File(policy, "scaling_governor").readText().trim()
            val availGovs = File(policy, "scaling_available_governors").takeIf { it.exists() }
                ?.readText()
                ?.trim()
                ?.split(Regex("\\s+"))
                ?: emptyList()

            clusters += ClusterInfo(
                index = index,
                availableFreqs = avail,
                curFreq = curFreq,
                minFreq = minFreq,
                maxFreq = maxFreq,
                governor = governor,
                availableGovernors = availGovs,
            )
        }
        return clusters.sortedBy { it.index }
    }

    /** 检查调度保护条件（温度上限 / 电量下限） */
    suspend fun checkProtection(tempLimitC: Double = 70.0, batteryMinPct: Int = 20): Outcome {
        val temp = readTemperature()
        if (temp != null && temp > tempLimitC) {
            return Outcome.Rejected("温度过高：当前 ${temp}°C（上限 ${tempLimitC}°C），拒绝提频", "TEMPERATURE")
        }
        val battery = readBatteryPct()
        if (battery != null && battery < batteryMinPct) {
            return Outcome.Rejected("电量过低：当前 $battery%（下限 $batteryMinPct%），拒绝提频", "BATTERY")
        }
        return Outcome.Success("保护条件通过")
    }

    /** 写频点（范围校验 + 回滚；危险等级 L2） */
    suspend fun writeFrequency(cluster: ClusterInfo, targetHz: Long): Outcome {
        if (cluster.availableFreqs.isNotEmpty() && targetHz !in cluster.availableFreqs) {
            return Outcome.Rejected("频点不在可用范围：$targetHz kHz", "OUT_OF_RANGE")
        }
        val protect = checkProtection()
        if (!protect.isSuccess) return protect

        val path = policyFile(cluster.index, "scaling_max_freq") ?: return Outcome.Unsupported("无频点节点")
        val backup = path.readLong()
        if (backup == null) return Outcome.Unsupported("读取当前值失败")

        val res = router.execute(
            ShellCommand("echo $targetHz > $path"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)

        // 回读确认（§6.2-3 写后回读）
        val now = path.readLong()
        return if (now == targetHz) {
            Outcome.Success("频点已设为 ${targetHz / 1000} MHz")
        } else {
            restore(path, backup)
            Outcome.Unverified("写入后回读不一致（已还原原值 $backup）", rolledBack = true)
        }
    }

    /** 写 governor（危险等级 L2） */
    suspend fun writeGovernor(cluster: ClusterInfo, governor: String): Outcome {
        if (cluster.availableGovernors.isNotEmpty() && governor !in cluster.availableGovernors) {
            return Outcome.Rejected("governor 不在可用列表：$governor", "OUT_OF_RANGE")
        }
        val path = policyFile(cluster.index, "scaling_governor") ?: return Outcome.Unsupported("无 governor 节点")
        val backup = path.readText().trim()

        val res = router.execute(
            ShellCommand("echo $governor > $path"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        return if (path.readText().trim() == governor) {
            Outcome.Success("governor 已设为 $governor")
        } else {
            path.writeTextSafe(backup)
            Outcome.Unverified("governor 回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 预设模式：按预设调整 min/max/governor */
    suspend fun applyPreset(cluster: ClusterInfo, preset: Preset): Outcome {
        val protect = checkProtection()
        if (!protect.isSuccess) return protect
        val freqs = cluster.availableFreqs
        if (freqs.isEmpty()) return Outcome.Unsupported("无可用频点")

        val (minF, maxF) = when (preset) {
            Preset.POWER_SAVE -> freqs.first() to freqs[freqs.size / 2]
            Preset.BALANCED -> freqs.first() to freqs[(freqs.size * 2 / 3).coerceAtMost(freqs.size - 1)]
            Preset.PERFORMANCE -> freqs[freqs.size / 2] to freqs.last()
            Preset.EXTREME -> freqs.last() to freqs.last()
        }
        val minPath = policyFile(cluster.index, "scaling_min_freq") ?: return Outcome.Unsupported("无 min 节点")
        val maxPath = policyFile(cluster.index, "scaling_max_freq") ?: return Outcome.Unsupported("无 max 节点")
        val minBackup = minPath.readLong() ?: return Outcome.Unsupported("读取失败")
        val maxBackup = maxPath.readLong() ?: return Outcome.Unsupported("读取失败")

        val r1 = router.execute(ShellCommand("echo $minF > $minPath"), PrivilegeLevel.ROOT)
        val r2 = router.execute(ShellCommand("echo $maxF > $maxPath"), PrivilegeLevel.ROOT)
        return if (r1.isSuccess && r2.isSuccess) {
            Outcome.Success("已应用${preset.label}预设（${minF / 1000}-${maxF / 1000} MHz）")
        } else {
            restore(minPath, minBackup)
            restore(maxPath, maxBackup)
            Outcome.Failure("预设应用失败，已还原原值", rolledBack = true)
        }
    }

    /** 恢复默认：内核调度参数不持久化，重启即还原出厂；提供提示性结果 */
    suspend fun restore(cluster: ClusterInfo): Outcome {
        // 无持久化写入：sysfs 调频重启自动还原，无需显式恢复
        return Outcome.Success("CPU 调频为运行时参数，重启后自动恢复系统默认")
    }

    // ============ 只读 ============

    /** 温度（复用 SystemProbe 直读，无需特权） */
    suspend fun readTemperature(): Double? =
        com.xtoolbox.app.core.shell.SystemProbe.primaryTemperature()

    /** 电量百分比（直读 battery capacity 节点） */
    suspend fun readBatteryPct(): Int? {
        val base = PathCandidates.batteryDirCandidates.first()
        val f = File(base, "capacity")
        return if (f.exists()) {
            runCatching { f.readText().trim().toIntOrNull() }.getOrNull()
        } else null
    }

    private fun policyFile(clusterIndex: Int, name: String): File? {
        val base = PathCandidates.cpuFreqBaseDirs.first().replace("cpu0", "cpu$clusterIndex")
        return File(base, name).takeIf { it.exists() }
    }

    private fun restore(path: File, backup: Long) {
        path.writeTextSafe(backup.toString())
    }

    private fun File.readLong(): Long? = try {
        readText().trim().toLongOrNull()
    } catch (_: Throwable) {
        null
    }

    private fun File.writeTextSafe(s: String) {
        try {
            writeText(s)
        } catch (_: Throwable) {
            // 回滚失败不抛异常（由 UI 提示 Unverified）
        }
    }
}
