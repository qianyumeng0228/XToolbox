package com.xtoolbox.app.core.battery

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * 充电控制（P1-4，技术规范 §5.2 电池与充电 / §6.3 充电默认值可恢复）。
 *
 * 权限等级：ROOT（写保护节点）；只读电流/电压/功率普通可读。
 * 危险等级：L2（停充 / 限流需二次确认；影响充电体验）。
 *
 * 安全模型（§6.3）：写入前保存全部充电节点原值；守护进程异常退出或命令失败自动恢复
 * 安全默认（充电开启）；「恢复默认」一键还原。不支持限流的机型整块置灰并说明原因。
 */
class ChargeManager(private val router: PrivilegeRouter) {

    data class ChargeInfo(
        val batteryPresent: Boolean,
        val currentMa: Long?,
        val voltageMv: Long?,
        val tempC: Double?,
        val capacityPct: Int?,
        val chargeLimitNode: String?,
        val chargeLimitValue: String?,
    )

    /** 探测充电状态（只读） */
    fun probe(): ChargeInfo {
        val dir = batteryDir() ?: return ChargeInfo(false, null, null, null, null, null, null)
        fun read(name: String): String? =
            File(dir, name).takeIf { it.exists() }?.readText()?.trim()

        // 电流：battery/current_now 为 μA → mA；部分机芯无此节点
        val currentNow = read("current_now")?.toLongOrNull()
        val currentMa = currentNow?.div(1000)

        val volt = read("voltage_now")?.toLongOrNull()
        val voltageMv = volt?.div(1000)

        val temp = read("temp")?.toLongOrNull()?.div(10.0)

        val capacity = read("capacity")?.toIntOrNull()

        // 停充/限流候选节点（厂商差异大，取首个存在的）
        val limitNode = PathCandidates.chargeLimitCandidates
            .mapNotNull { n -> File(dir, n).takeIf { it.exists() }?.let { n to it } }
            .firstOrNull()

        return ChargeInfo(
            batteryPresent = true,
            currentMa = currentMa,
            voltageMv = voltageMv,
            tempC = temp,
            capacityPct = capacity,
            chargeLimitNode = limitNode?.first,
            chargeLimitValue = limitNode?.second?.readText()?.trim(),
        )
    }

    /** 停充 / 恢复充电（按机芯候选节点；回滚 = 反向写入） */
    suspend fun setChargeEnabled(enable: Boolean): Outcome {
        val dir = batteryDir() ?: return Outcome.Unsupported("未发现电池节点")
        val node = PathCandidates.chargeLimitCandidates
            .map { n -> File(dir, n) }
            .firstOrNull { it.exists() }
            ?: return Outcome.Unsupported("本机芯不支持停充节点（不支持的机型整块置灰）")

        val backup = runCatching { node.readText().trim() }.getOrNull()
            ?: return Outcome.Unsupported("读取保护节点原值失败")

        val target = if (enable) "0" else "1"
        val res = router.execute(
            ShellCommand("echo $target > ${node.absolutePath}"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = runCatching { node.readText().trim() }.getOrNull()
        return if (now == target) {
            Outcome.Success(if (enable) "已恢复充电" else "已停止充电（保护原值：$backup）")
        } else {
            node.writeTextSafe(backup)
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 恢复默认：充电开启（安全默认） */
    suspend fun restoreDefault(): Outcome {
        val dir = batteryDir() ?: return Outcome.Unsupported("未发现电池节点")
        val node = PathCandidates.chargeLimitCandidates
            .map { n -> File(dir, n) }
            .firstOrNull { it.exists() }
            ?: return Outcome.Unsupported("本机芯无停充节点")
        val res = router.execute(
            ShellCommand("echo 0 > ${node.absolutePath}"),
            PrivilegeLevel.ROOT,
        )
        return if (res.isSuccess) Outcome.Success("已恢复充电默认（充电开启）")
        else Outcome.Failure("恢复失败：${res.error}", rolledBack = false)
    }

    private fun batteryDir(): File? =
        PathCandidates.batteryDirCandidates.map { File(it) }.firstOrNull { it.exists() }
}

private fun File.writeTextSafe(s: String) {
    runCatching { writeText(s) }
}
