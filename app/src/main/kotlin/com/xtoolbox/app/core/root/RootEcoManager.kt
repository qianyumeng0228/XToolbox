package com.xtoolbox.app.core.root

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * Root 生态检测与模块管理（§3.1 Root/Xposed 生态 / §6.2-16 不假定单一 Root 框架）。
 *
 * Magisk / KernelSU / APatch 分别探测（目录与策略不得混用），模块列表只读 + 启停（disable 标记）。
 * LSPosed 经包名探测。危险等级：模块启停 L2（模块异常可致系统卡顿，提供还原）。
 * 分区刷写（boot/init_boot 等）风险最高，仅提供引导说明，不直接执行刷写（§1.1 / §6.3 刷写八步由用户侧工具完成）。
 */
class RootEcoManager(private val router: PrivilegeRouter) {

    enum class RootFramework(val label: String, val detectCmd: String, val moduleDir: String?) {
        MAGISK("Magisk", "magisk -v", "/data/adb/modules"),
        KERNELSU("KernelSU", "ksud -V", "/data/adb/ksu/modules"),
        APATCH("APatch", "apd -V", "/data/adb/ap/modules"),
    }

    data class RootStatus(
        val magisk: Boolean,
        val kernelSu: Boolean,
        val apatch: Boolean,
        val magiskVersion: String?,
        val lsposedInstalled: Boolean,
    )

    data class Module(
        val framework: String,
        val id: String,
        val name: String?,
        val version: String?,
        val description: String?,
        val enabled: Boolean,
        val dir: String,
    )

    /** 探测 Root 框架（§6.2-16 分开探测） */
    suspend fun probeFrameworks(): RootStatus {
        val magisk = runCommand(RootFramework.MAGISK.detectCmd)
        val ksu = runCommand(RootFramework.KERNELSU.detectCmd)
        val ap = runCommand(RootFramework.APATCH.detectCmd)
        val lsposed = router.execute(
            ShellCommand("pm path org.lsposed.manager"),
            PrivilegeLevel.ROOT,
        ).isSuccess
        return RootStatus(
            magisk = magisk != null,
            kernelSu = ksu != null,
            apatch = ap != null,
            magiskVersion = magisk,
            lsposedInstalled = lsposed,
        )
    }

    /** 枚举已装模块（读 module.prop；只读） */
    suspend fun listModules(): List<Module> {
        val result = mutableListOf<Module>()
        for (fw in RootFramework.entries) {
            val dir = fw.moduleDir ?: continue
            val res = router.execute(ShellCommand("ls $dir"), PrivilegeLevel.ROOT)
            if (!res.isSuccess) continue
            res.stdout.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.forEach { id ->
                val prop = "$dir/$id/module.prop"
                val propText = runCatching {
                    router.execute(ShellCommand("cat $prop"), PrivilegeLevel.ROOT).stdout
                }.getOrNull() ?: ""
                fun prop(key: String): String? =
                    propText.lineSequence().firstOrNull { it.startsWith("$key=") }?.substringAfter('=')?.trim()
                // 模块启用状态：disable 标记文件存在 = 已禁用（test 退出码判定）
                val disableCheck = router.execute(ShellCommand("test -f $dir/$id/disable"), PrivilegeLevel.ROOT)
                val enabled = !disableCheck.isSuccess
                result += Module(
                    framework = fw.label,
                    id = id,
                    name = prop("name") ?: id,
                    version = prop("version"),
                    description = prop("description"),
                    enabled = enabled,
                    dir = "$dir/$id",
                )
            }
        }
        return result.sortedBy { it.framework }
    }

    /** 模块启停（L2；disable 标记文件，可还原） */
    suspend fun setModuleEnabled(framework: String, moduleDir: String, enabled: Boolean): Outcome {
        val disableFile = "$moduleDir/disable"
        val res = if (enabled) {
            router.execute(ShellCommand("rm -f $disableFile"), PrivilegeLevel.ROOT)
        } else {
            router.execute(ShellCommand("touch $disableFile"), PrivilegeLevel.ROOT)
        }
        return if (res.isSuccess) {
            Outcome.Success(if (enabled) "模块已启用（重启后生效）" else "模块已禁用（重启后生效）")
        } else {
            Outcome.Failure("操作失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
        }
    }

    private suspend fun runCommand(cmd: String): String? {
        val res = router.execute(ShellCommand(cmd), PrivilegeLevel.ROOT)
        if (!res.isSuccess) return null
        val out = res.stdout.trim()
        return out.takeIf { it.isNotEmpty() && !it.startsWith("Usage") }
    }
}
