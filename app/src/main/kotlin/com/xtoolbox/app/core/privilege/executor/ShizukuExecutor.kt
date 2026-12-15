package com.xtoolbox.app.core.privilege.executor

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import com.xtoolbox.app.core.shell.ShizukuClient

/**
 * Shizuku 执行器：以 shell(UID 2000) 身份执行命令。
 * 覆盖：pm / am / appops / settings / dumpsys / cmd。
 * 兼容 ShizukuX Drop-In（同包名 moe.shizuku.privileged.api）。
 */
class ShizukuExecutor(private val client: ShizukuClient) : Executor {
    override val level: PrivilegeLevel = PrivilegeLevel.SHIZUKU

    override suspend fun run(command: ShellCommand): ShellResult = client.exec(command)
}
