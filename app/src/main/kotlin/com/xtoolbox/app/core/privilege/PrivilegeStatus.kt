package com.xtoolbox.app.core.privilege

/**
 * 权限体检结果：一次探测的完整快照，供首页权限卡与「我的」页展示。
 */
data class PrivilegeStatus(
    val max: PrivilegeLevel,
    val shizukuReady: Boolean,
    val rootReady: Boolean,
    val doActive: Boolean,
) {
    companion object {
        fun unknown() = PrivilegeStatus(
            max = PrivilegeLevel.NORMAL,
            shizukuReady = false,
            rootReady = false,
            doActive = false,
        )
    }
}
