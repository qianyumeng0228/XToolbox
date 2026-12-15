package com.xtoolbox.app.core.display

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 帧率会话管理（P1-3，技术规范 §3.3 刷新率 peak/min + 场景引擎联动）。
 *
 * 权限等级：SHIZUKU（写 Settings）/ ROOT（部分厂商私有帧率白名单）。
 * 危险等级：L1（可撤销，普通确认；帧率设置 10 秒确认倒计时，超时自动还原）。
 *
 * 两条机制并列展示（§3.3）：
 *  - 全局档位：Settings 的 peak_refresh_rate / min_refresh_rate（MIUI 等支持）；
 *  - 应用级帧率：部分厂商（Scene 同款）支持按包名锁定刷新率（vendor 私有设置，探测不到即不支持）。
 */
class RefreshRateManager(private val router: PrivilegeRouter) {

    data class RefreshRateState(
        val peakRate: Float?,   // Settings 读取值（Hz）
        val minRate: Float?,
        val appOverrideSupported: Boolean,
    )

    /** 探测当前帧率档位（Shizuku 读 Settings） */
    suspend fun probe(): RefreshRateState {
        val peak = readSetting("peak_refresh_rate")?.toFloatOrNull()
        val min = readSetting("min_refresh_rate")?.toFloatOrNull()
        // 应用级覆盖：Scene 类工具经 vendor 私有设置，探测典型键是否存在（不存在即不支持）
        val appKeys = listOf("peak_refresh_rate", "min_refresh_rate")
        val appSupported = appKeys.any { readSetting("${it}_app") != null } ||
            runCatching {
                router.execute(
                    ShellCommand("settings get global peak_refresh_rate"),
                    PrivilegeLevel.SHIZUKU,
                ).stdout.trim().isNotBlank()
            }.getOrDefault(false)
        return RefreshRateState(peak, min, appSupported)
    }

    /** 写全局峰值帧率（10 秒倒计时由 UI 层控制；回滚 = 还原原值） */
    suspend fun writePeak(rateHz: Float): Outcome {
        val backup = readSetting("peak_refresh_rate") ?: ""
        val res = router.execute(
            ShellCommand("settings put global peak_refresh_rate $rateHz"),
            PrivilegeLevel.SHIZUKU,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = readSetting("peak_refresh_rate")
        return if (now == rateHz.toString()) {
            Outcome.Success("峰值刷新率已设为 ${rateHz}Hz")
        } else {
            if (backup.isNotBlank()) {
                router.execute(ShellCommand("settings put global peak_refresh_rate $backup"), PrivilegeLevel.SHIZUKU)
            }
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 写全局最小帧率（回滚同上） */
    suspend fun writeMin(rateHz: Float): Outcome {
        val backup = readSetting("min_refresh_rate") ?: ""
        val res = router.execute(
            ShellCommand("settings put global min_refresh_rate $rateHz"),
            PrivilegeLevel.SHIZUKU,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = readSetting("min_refresh_rate")
        return if (now == rateHz.toString()) {
            Outcome.Success("最小刷新率已设为 ${rateHz}Hz")
        } else {
            if (backup.isNotBlank()) {
                router.execute(ShellCommand("settings put global min_refresh_rate $backup"), PrivilegeLevel.SHIZUKU)
            }
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 还原默认（清除写入的档位） */
    suspend fun restoreDefaults(): Outcome {
        val r1 = router.execute(ShellCommand("settings delete global peak_refresh_rate"), PrivilegeLevel.SHIZUKU)
        val r2 = router.execute(ShellCommand("settings delete global min_refresh_rate"), PrivilegeLevel.SHIZUKU)
        return if (r1.isSuccess && r2.isSuccess) Outcome.Success("已还原默认刷新率")
        else Outcome.Failure("还原失败：${r1.error ?: r2.error}", rolledBack = false)
    }

    private suspend fun readSetting(key: String): String? {
        val res = router.execute(ShellCommand("settings get global $key"), PrivilegeLevel.SHIZUKU)
        if (!res.isSuccess) return null
        val v = res.stdout.trim()
        return v.takeUnless { it == "null" || it.isEmpty() }
    }
}
