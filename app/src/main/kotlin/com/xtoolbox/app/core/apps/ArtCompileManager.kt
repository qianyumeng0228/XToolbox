package com.xtoolbox.app.core.apps

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * ART 编译管理（§3.3 细项：cmd package compile speed / speed-profile / verify + 恢复默认）。
 *
 * 权限等级：SHIZUKU（免 Root 可执行部分模式）。危险等级：L1（可撤销，编译结果可在系统重启后缓存）。
 * 回滚 = [reset]（--reset 恢复系统默认编译模式）。
 */
class ArtCompileManager(private val router: PrivilegeRouter) {

    enum class CompileMode(val label: String, val flag: String, val desc: String) {
        SPEED("speed", "speed", "全部方法 AOT 编译，启动最快，首次编译耗时"),
        SPEED_PROFILE("speed-profile", "speed-profile", "基于使用 profile 编译热路径，平衡"),
        VERIFY("verify", "verify", "仅校验，不预编译，省空间"),
    }

    /** 编译指定应用（dangerLevel L1；可 reset 撤销） */
    suspend fun compile(packageName: String, mode: CompileMode): Outcome {
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) {
            return Outcome.Rejected("包名非法：$packageName", "BAD_PACKAGE")
        }
        val res = router.execute(
            ShellCommand("cmd package compile -m ${mode.flag} $packageName"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) {
            Outcome.Success("${packageName} 已按 ${mode.label} 模式编译")
        } else {
            when {
                res.stdout.contains("no longer needed", ignoreCase = true) -> Outcome.Unsupported("该系统无需 ART 编译")
                else -> Outcome.Failure("编译失败：${res.error ?: res.stdout.take(120)}", rolledBack = false)
            }
        }
    }

    /** 编译全部应用（--full） */
    suspend fun compileAll(mode: CompileMode): Outcome {
        val res = router.execute(
            ShellCommand("cmd package compile -m ${mode.flag} -a"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) Outcome.Success("全部应用已按 ${mode.label} 模式编译")
        else Outcome.Failure("编译失败：${res.error ?: res.stdout.take(120)}", rolledBack = false)
    }

    /** 恢复默认编译模式（回滚入口） */
    suspend fun reset(packageName: String?): Outcome {
        val target = packageName ?: "-a"
        val res = router.execute(
            ShellCommand("cmd package compile --reset $target"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) Outcome.Success("已恢复默认编译模式")
        else Outcome.Failure("恢复失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
    }
}
