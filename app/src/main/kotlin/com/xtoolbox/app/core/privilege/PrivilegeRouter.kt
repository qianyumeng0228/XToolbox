package com.xtoolbox.app.core.privilege

import android.content.Context
import com.xtoolbox.app.core.privilege.executor.DeviceOwnerExecutor
import com.xtoolbox.app.core.privilege.executor.Executor
import com.xtoolbox.app.core.privilege.executor.NormalExecutor
import com.xtoolbox.app.core.privilege.executor.RootExecutor
import com.xtoolbox.app.core.privilege.executor.ShizukuExecutor
import com.xtoolbox.app.core.shell.DeviceOwnerProbe
import com.xtoolbox.app.core.shell.RootClient
import com.xtoolbox.app.core.shell.ShizukuClient

/**
 * 统一权限调度器：X工具箱的中枢。
 *
 * 职责：
 *  1. 探测设备当前最高可用权限档位（带缓存，可强制刷新）；
 *  2. 把「功能声明的最低档位」路由到对应执行器；
 *  3. 权限不足时返回 insufficient，由 UI 层引导升级。
 *
 * 新增权限来源 = 新增 Executor + 注册到 map，上层零改动。
 */
class PrivilegeRouter(
    private val shizukuClient: ShizukuClient,
    private val rootClient: RootClient,
    private val doProbes: List<DeviceOwnerProbe>,
    @Suppress("unused") private val context: Context,
) {

    private val executors: Map<PrivilegeLevel, Executor> = mapOf(
        PrivilegeLevel.NORMAL to NormalExecutor(),
        PrivilegeLevel.SHIZUKU to ShizukuExecutor(shizukuClient),
        PrivilegeLevel.DEVICE_OWNER to DeviceOwnerExecutor(shizukuClient),
        PrivilegeLevel.ROOT to RootExecutor(rootClient, shizukuClient),
    )

    @Volatile
    private var cached: PrivilegeLevel? = null

    /** 探测最高可用档位（默认走缓存，refresh=true 时强制重测） */
    suspend fun detectMaxPrivilege(refresh: Boolean = false): PrivilegeLevel {
        if (!refresh) {
            cached?.let { return it }
        }
        val level = detect()
        cached = level
        return level
    }

    /** 让缓存失效（例如用户刚在系统设置里完成授权后调用） */
    fun invalidateCache() {
        cached = null
    }

    /** 执行命令：自动路由到当前最高可用执行器；权限不足返回 insufficient */
    suspend fun execute(command: ShellCommand, minPrivilege: PrivilegeLevel): ShellResult {
        val current = detectMaxPrivilege()
        if (!current.satisfies(minPrivilege)) {
            return ShellResult.insufficient(minPrivilege, current)
        }
        return executors.getValue(current).run(command)
    }

    private suspend fun detect(): PrivilegeLevel = when {
        rootClient.isRoot() -> PrivilegeLevel.ROOT
        doProbes.any { it.isActive() } -> PrivilegeLevel.DEVICE_OWNER
        shizukuClient.isReady() -> PrivilegeLevel.SHIZUKU
        else -> PrivilegeLevel.NORMAL
    }
}
