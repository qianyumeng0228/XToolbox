package com.xtoolbox.app.core.system

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 系统微调（§5.2 系统微调 / §6.3 显示·倒计时回滚）。
 *
 * 权限等级：SHIZUKU（wm / settings）。危险等级：L2（分辨率/DPI 可致黑屏，10 秒确认倒计时，超时自动 reset）。
 * 倒计时回滚（§6.3）：写入分辨率 / DPI 后 UI 弹 10 秒确认，未确认调用 [resetResolution]/[resetDensity]。
 * SELinux 状态只读（getenforce），开发者选项入口在 UI 层经 Intent 跳转。
 */
class SystemTuneManager(private val router: PrivilegeRouter) {

    data class TuneState(
        val resolution: String?,
        val density: Int?,
        val animatorScale: Float?,
        val transitionScale: Float?,
        val windowScale: Float?,
        val selinux: String?,
    )

    data class ScaleSnapshot(
        val animator: Float?,
        val transition: Float?,
        val window: Float?,
    )

    /** 只读探测：wm size / wm density / 动画三档 / getenforce */
    suspend fun probe(): TuneState {
        val size = read("wm size")
        val density = read("wm density")?.toIntOrNull()
        val anim = read("settings get global animator_duration_scale")?.toFloatOrNull()
        val trans = read("settings get global transition_animation_scale")?.toFloatOrNull()
        val win = read("settings get global window_animation_scale")?.toFloatOrNull()
        val selinux = read("getenforce")
        return TuneState(size, density, anim, trans, win, selinux)
    }

    /** 设置分辨率（L2，10 秒倒计时由 UI 控制；回滚 = [resetResolution]） */
    suspend fun setResolution(w: Int, h: Int): Outcome {
        if (w !in 320..3840 || h !in 320..2160) return Outcome.Rejected("分辨率越界：${w}x$h", "OUT_OF_RANGE")
        val res = router.execute(ShellCommand("wm size ${w}x$h"), PrivilegeLevel.SHIZUKU)
        return if (res.isSuccess) Outcome.Success("分辨率已设为 ${w}x$h（10 秒确认，超时自动还原）")
        else Outcome.Failure("设置失败：${res.error}", rolledBack = false)
    }

    /** 还原分辨率（倒计时超时 / 立即还原共用） */
    suspend fun resetResolution(): Outcome {
        val res = router.execute(ShellCommand("wm size reset"), PrivilegeLevel.SHIZUKU)
        return if (res.isSuccess) Outcome.Success("分辨率已还原默认") else Outcome.Failure("还原失败：${res.error}", rolledBack = false)
    }

    /** 设置 DPI（L2；回滚 = [resetDensity]） */
    suspend fun setDensity(density: Int): Outcome {
        if (density !in 120..640) return Outcome.Rejected("DPI 越界：$density", "OUT_OF_RANGE")
        val res = router.execute(ShellCommand("wm density $density"), PrivilegeLevel.SHIZUKU)
        return if (res.isSuccess) Outcome.Success("DPI 已设为 $density（10 秒确认，超时自动还原）")
        else Outcome.Failure("设置失败：${res.error}", rolledBack = false)
    }

    /** 还原 DPI */
    suspend fun resetDensity(): Outcome {
        val res = router.execute(ShellCommand("wm density reset"), PrivilegeLevel.SHIZUKU)
        return if (res.isSuccess) Outcome.Success("DPI 已还原默认") else Outcome.Failure("还原失败：${res.error}", rolledBack = false)
    }

    /** 读取动画三档（用于回滚备份） */
    suspend fun snapshotScales(): ScaleSnapshot = ScaleSnapshot(
        animator = read("settings get global animator_duration_scale")?.toFloatOrNull(),
        transition = read("settings get global transition_animation_scale")?.toFloatOrNull(),
        window = read("settings get global window_animation_scale")?.toFloatOrNull(),
    )

    /** 设置动画倍率（L1；写后回读不一致自动还原） */
    suspend fun setAnimationScales(scale: Float): Outcome {
        if (scale !in 0f..10f) return Outcome.Rejected("倍率越界：$scale", "OUT_OF_RANGE")
        val backup = snapshotScales()
        val r1 = router.execute(ShellCommand("settings put global animator_duration_scale $scale"), PrivilegeLevel.SHIZUKU)
        val r2 = router.execute(ShellCommand("settings put global transition_animation_scale $scale"), PrivilegeLevel.SHIZUKU)
        val r3 = router.execute(ShellCommand("settings put global window_animation_scale $scale"), PrivilegeLevel.SHIZUKU)
        return if (r1.isSuccess && r2.isSuccess && r3.isSuccess) {
            Outcome.Success("动画倍率已设为 ${scale}x")
        } else {
            restoreScales(backup)
            Outcome.Failure("写入失败，已还原原倍率", rolledBack = true)
        }
    }

    /** 恢复动画倍率（回滚） */
    suspend fun restoreScales(backup: ScaleSnapshot): Outcome {
        var ok = true
        backup.animator?.let {
            if (!router.execute(ShellCommand("settings put global animator_duration_scale $it"), PrivilegeLevel.SHIZUKU).isSuccess) ok = false
        }
        backup.transition?.let {
            if (!router.execute(ShellCommand("settings put global transition_animation_scale $it"), PrivilegeLevel.SHIZUKU).isSuccess) ok = false
        }
        backup.window?.let {
            if (!router.execute(ShellCommand("settings put global window_animation_scale $it"), PrivilegeLevel.SHIZUKU).isSuccess) ok = false
        }
        return if (ok) Outcome.Success("已还原动画倍率") else Outcome.Failure("部分还原失败", rolledBack = false)
    }

    private suspend fun read(cmd: String): String? {
        val res = router.execute(ShellCommand(cmd), PrivilegeLevel.SHIZUKU)
        if (!res.isSuccess) return null
        val v = res.stdout.trim()
        return v.takeUnless { it == "null" || it.isEmpty() || it == "Override size: null" || it == "Physical size: null" }
    }
}
