package com.xtoolbox.app.core.privilege.executor

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult

/**
 * 普通模式执行器：沙盒内没有 shell 能力。
 * 普通模式能做的（读系统信息、应用列表）不走 shell，由功能代码直接调用系统 API。
 */
class NormalExecutor : Executor {
    override val level: PrivilegeLevel = PrivilegeLevel.NORMAL

    override suspend fun run(command: ShellCommand): ShellResult =
        ShellResult.unsupported(PrivilegeLevel.NORMAL)
}
