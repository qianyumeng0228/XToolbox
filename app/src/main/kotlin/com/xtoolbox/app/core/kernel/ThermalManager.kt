package com.xtoolbox.app.core.kernel

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * 温控管理（§3.3 温控细项：zone→type 映射；§3.1 温控抑制阈值）。
 *
 * 权限等级：NORMAL（只读 zone 映射）/ ROOT（写冷却设备阈值，极少机型可写）。
 * 规范要求：找到 thermal_zone 必须读 type 建立 zone→热源映射；映射不明标记为「不确定」，
 * 不允许显示假值。抑制阈值（冷却设备 cur_state）只读展示，可写性探测后决定是否开放。
 */
class ThermalManager(private val router: PrivilegeRouter) {

    data class ThermalZone(
        val index: Int,
        val type: String?,
        val tempC: Double?,
        val mapped: Boolean,   // type 可映射到热源名
        val sourceHint: String, // 热源映射提示
    )

    data class CoolingDevice(
        val index: Int,
        val type: String?,
        val curState: Int?,
        val maxState: Int?,
        val writable: Boolean,
    )

    /** 枚举 thermal_zone 并读取 type 映射（只读） */
    fun probeZones(): List<ThermalZone> {
        val root = PathCandidates.thermalZoneRootCandidates.firstOrNull { File(it).exists() }
            ?: return emptyList()
        val zoneDir = File(root, "thermal_zone")
        if (!zoneDir.exists()) return emptyList()
        val zones = zoneDir.listFiles()?.filter { it.name.matches(Regex("thermal_zone\\d+")) }
            ?.sortedBy { it.name.removePrefix("thermal_zone").toIntOrNull() ?: 0 }
            ?: return emptyList()

        return zones.mapNotNull { z ->
            val index = z.name.removePrefix("thermal_zone").toIntOrNull() ?: return@mapNotNull null
            val type = runCatching { File(z, "type").readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
            val tempRaw = runCatching { File(z, "temp").readText().trim() }.getOrNull()?.toIntOrNull()
            val tempC = tempRaw?.div(1000.0)
            val hint = mapZoneType(type)
            ThermalZone(
                index = index,
                type = type,
                tempC = tempC,
                mapped = hint != null,
                sourceHint = hint ?: "热源映射未知（标记为不确定，不估算）",
            )
        }
    }

    /** 枚举冷却设备（只读；探测可写性） */
    suspend fun probeCooling(): List<CoolingDevice> {
        val root = PathCandidates.coolingDeviceRootCandidates.firstOrNull { File(it).exists() }
            ?: return emptyList()
        val cdDir = File(root)
        if (!cdDir.exists()) return emptyList()
        val devices = cdDir.listFiles()?.filter { it.name.matches(Regex("cooling_device\\d+")) }
            ?.sortedBy { it.name.removePrefix("cooling_device").toIntOrNull() ?: 0 }
            ?: return emptyList()
        val result = mutableListOf<CoolingDevice>()
        for (d in devices) {
            val index = d.name.removePrefix("cooling_device").toIntOrNull() ?: continue
            val type = runCatching { File(d, "type").readText().trim() }.getOrNull()
            val cur = runCatching { File(d, "cur_state").readText().trim().toInt() }.getOrNull()
            val max = runCatching { File(d, "max_state").readText().trim().toInt() }.getOrNull()
            val writable = runCatching {
                val res = router.execute(
                    ShellCommand("test -w ${File(d, "cur_state").absolutePath} && echo OK"),
                    PrivilegeLevel.ROOT,
                )
                res.isSuccess && res.stdout.contains("OK")
            }.getOrDefault(false)
            result += CoolingDevice(index, type, cur, max, writable)
        }
        return result
    }

    /** 设置冷却设备抑制档位（仅可写设备开放；L2，回滚 = 原值） */
    suspend fun writeCoolingState(index: Int, state: Int): Outcome {
        val dir = File(File(PathCandidates.coolingDeviceRootCandidates.first()), "cooling_device$index")
        val node = File(dir, "cur_state")
        if (!node.exists()) return Outcome.Unsupported("冷却设备 $index 不存在")
        val backup = runCatching { node.readText().trim().toInt() }.getOrNull()
            ?: return Outcome.Unsupported("读取失败")
        val max = runCatching { File(dir, "max_state").readText().trim().toInt() }.getOrNull() ?: 0
        if (state !in 0..max) return Outcome.Rejected("抑制档位越界：$state（0-$max）", "OUT_OF_RANGE")
        val res = router.execute(
            ShellCommand("echo $state > ${node.absolutePath}"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = runCatching { node.readText().trim().toInt() }.getOrNull()
        return if (now == state) {
            Outcome.Success("冷却设备 $index 已设档位 $state")
        } else {
            node.writeTextSafe(backup.toString())
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 热源映射表（type → 热源），映射不明返回 null */
    private fun mapZoneType(type: String?): String? = when {
        type == null -> null
        type.contains("cpu") -> "CPU 热源"
        type.contains("gpu") -> "GPU 热源"
        type.contains("batt") || type.contains("charger") -> "电池/充电热源"
        type.contains("apc") || type.contains("soc") || type.contains("mtkts") -> "SoC 热源"
        type.contains("camera") || type.contains("cam") -> "相机热源"
        type.contains("flash") -> "闪光灯/存储热源"
        type.contains("wifi") || type.contains("modem") -> "无线/基带热源"
        type.contains("tsens") -> "高通 tsens 总温"
        type.contains("pmic") || type.contains("pm") -> "电源管理 IC 热源"
        type.contains("quiet") -> "扬声器热源"
        else -> null
    }
}

private fun File.writeTextSafe(s: String) {
    runCatching { writeText(s) }
}
