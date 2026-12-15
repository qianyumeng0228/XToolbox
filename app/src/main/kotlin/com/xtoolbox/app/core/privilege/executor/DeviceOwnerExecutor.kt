package com.xtoolbox.app.core.privilege.executor

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import com.xtoolbox.app.core.shell.ShizukuClient

/**
 * DeviceOwner 执行器。
 *
 * 两种接入形态，对上层完全透明：
 *  1. ShizukuX 设备所有者模式：shell 会话内直接执行 dpm 命令；
 *  2. Dhizuku 借权（P2）：Dhizuku 持有 DO Binder，本应用经其 API 间接调用。
 *
 * 当前版本先统一走 ShizukuClient（覆盖形态 1），
 * 形态 2 在引入 Dhizuku API 依赖后在此封装。
 */
class DeviceOwnerExecutor(private val client: ShizukuClient) : Executor {
    override val level: PrivilegeLevel = PrivilegeLevel.DEVICE_OWNER

    override suspend fun run(command: ShellCommand): ShellResult = client.exec(command)
}
