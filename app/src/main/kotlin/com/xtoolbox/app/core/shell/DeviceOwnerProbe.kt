package com.xtoolbox.app.core.shell

import com.xtoolbox.app.core.privilege.ShellCommand

/**
 * DeviceOwner 探测探针：任一探针为 true 即视为 DO 能力可用。
 */
interface DeviceOwnerProbe {
    val name: String
    suspend fun isActive(): Boolean
}

/**
 * 探针 1：本应用自身即设备所有者。
 * 通过 shell 执行 dpm get-device-owner，输出包含本应用包名即成立。
 */
class SelfDeviceOwnerProbe(
    private val shizukuClient: ShizukuClient,
    private val packageName: String,
) : DeviceOwnerProbe {

    override val name: String = "自建 DO"

    override suspend fun isActive(): Boolean {
        val r = shizukuClient.exec(ShellCommand("dpm get-device-owner"))
        if (!r.isSuccess) return false
        return (r.stdout + r.stderr).contains(packageName)
    }
}

/**
 * 探针 2：ShizukuX 内置设备所有者借权（ShizukuX 集成 Dhizuku 同款能力）。
 * ShizukuX 服务端暴露 DO 兼容层（事务 10003）；binder 非空即视为 DO 借权可用。
 * 仅接受 ShizukuX 服务端——原版 Shizuku / 魔改分支 / 独立 Dhizuku 一律不算。
 */
class DhizukuProbe(private val auth: ShizukuXAuth) : DeviceOwnerProbe {

    override val name: String = "Dhizuku 借权"

    override suspend fun isActive(): Boolean = auth.deviceOwnerAvailable()
}
