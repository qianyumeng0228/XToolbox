package com.xtoolbox.app.core.system

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 高级重启（§3.3 高级重启分级 / §5.2 Root 生态）。
 *
 * 分级呈现（§3.3 细项）：软重启（zygote，L2）< 正常重启（L2）< recovery / bootloader（L3）< EDL（L3）。
 * 权限等级：ROOT（所有重启）/ Shizuku 部分受限。
 * 安全模型：L3 必须二次确认 + 阅读风险说明；EDL 仅「引导入口 + 说明」，不承诺救砖（§1.1 修正）。
 */
class RebootManager(private val router: PrivilegeRouter) {

    enum class RebootMode(val label: String, val dangerLevel: Int, val desc: String) {
        SOFT_RESTART("软重启", 2, "重启 zygote 与 SystemServer，不进 bootloader"),
        REBOOT("重启", 2, "正常重启系统"),
        RECOVERY("重启到 Recovery", 3, "进入 recovery 模式（刷机 / 双清）"),
        BOOTLOADER("重启到 Bootloader", 3, "进入 bootloader / fastboot"),
        EDL("引导至 EDL 模式", 3, "高通 EDL 9008 刷机模式；依赖 bootloader 状态，不承诺救砖"),
    }

    /** 执行重启（危险等级按模式；L3 需 UI 二次确认 + 阅读说明） */
    suspend fun execute(mode: RebootMode): Outcome {
        val cmd = when (mode) {
            RebootMode.SOFT_RESTART -> "setprop ctl.restart zygote"
            RebootMode.REBOOT -> "reboot"
            RebootMode.RECOVERY -> "reboot recovery"
            RebootMode.BOOTLOADER -> "reboot bootloader"
            RebootMode.EDL -> "reboot edl"
        }
        val res = router.execute(ShellCommand(cmd), PrivilegeLevel.ROOT)
        // reboot 命令成功后设备立即重启，命令通常无输出也视为成功
        return if (res.isSuccess || res.exitCode == 0) {
            Outcome.Success("已执行${mode.label}，设备将重启")
        } else {
            Outcome.Failure("执行失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
        }
    }
}
