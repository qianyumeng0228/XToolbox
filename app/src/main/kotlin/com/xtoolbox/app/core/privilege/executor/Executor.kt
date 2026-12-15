package com.xtoolbox.app.core.privilege.executor

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult

/**
 * 执行器抽象：每种权限来源对应一个 Executor。
 *
 * 新增权限来源（如未来的 ADB 直连）只需新增一个 Executor 并注册到 Router，
 * 上层功能零改动 —— 这是 PrivilegeRouter 架构的可扩展性所在。
 */
interface Executor {
    /** 本执行器代表的权限档位 */
    val level: PrivilegeLevel

    /** 执行命令并返回结构化结果（必须切 IO 线程调用） */
    suspend fun run(command: ShellCommand): ShellResult
}
