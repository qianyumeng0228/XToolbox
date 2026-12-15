package com.xtoolbox.app.core.privilege

/**
 * 四档权限模型（X工具箱核心概念）
 *
 * 每个功能只声明最低需要哪一档（minPrivilege），
 * 由 PrivilegeRouter 探测设备当前最高可用档位并自动路由。
 */
enum class PrivilegeLevel(val order: Int, val label: String, val desc: String) {
    NORMAL(0, "普通模式", "仅沙盒能力，可读系统信息"),
    SHIZUKU(1, "ShizukuX", "shell 权限：应用管控 / 系统设置 / 组件管理"),
    DEVICE_OWNER(2, "设备所有者", "静默安装 / 应用隐藏 / 设备策略 / 跨用户"),
    ROOT(3, "Root", "内核调校 / 分区 / remount / 深度美化");

    /** 当前档位是否满足最低要求 */
    fun satisfies(min: PrivilegeLevel): Boolean = order >= min.order
}
