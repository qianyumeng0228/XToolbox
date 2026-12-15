package com.xtoolbox.app.core.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.xtoolbox.app.core.privilege.PrivilegeLevel

/**
 * 九大模块注册表：工具页网格的数据源。
 * 每个模块声明最低权限档位，UI 据此显示徽标与升级引导。
 */
enum class ModuleId { SYSTEM, APPS, PERFORMANCE, KERNEL, MODULES, THEME, DEVICE, PRIVACY, TOOLS }

data class ModuleEntry(
    val id: ModuleId,
    val title: String,
    val subtitle: String,
    val minPrivilege: PrivilegeLevel,
    val icon: ImageVector,
)

object ToolRegistry {

    val modules: List<ModuleEntry> = listOf(
        ModuleEntry(ModuleId.SYSTEM, "系统调校", "属性 / DPI / Hosts / 设备伪装", PrivilegeLevel.SHIZUKU, Icons.Filled.Tune),
        ModuleEntry(ModuleId.APPS, "应用管控", "列表 / 冻结 / AppOps / 组件", PrivilegeLevel.SHIZUKU, Icons.Filled.Apps),
        ModuleEntry(ModuleId.PERFORMANCE, "性能监控", "FPS·P95 / 温度 / 网速浮窗", PrivilegeLevel.NORMAL, Icons.Filled.Speed),
        ModuleEntry(ModuleId.KERNEL, "内核调校", "CPU / GPU / 温控 / SWAP", PrivilegeLevel.ROOT, Icons.Filled.Memory),
        ModuleEntry(ModuleId.MODULES, "模块中心", "Magisk / KSU 模块管理", PrivilegeLevel.SHIZUKU, Icons.Filled.AcUnit),
        ModuleEntry(ModuleId.THEME, "系统美化", "主题 / 字体 / SystemUI / 按键", PrivilegeLevel.ROOT, Icons.Filled.Palette),
        ModuleEntry(ModuleId.DEVICE, "设备与刷机", "分区 / 镜像 / 刷机包", PrivilegeLevel.ROOT, Icons.Filled.SdStorage),
        ModuleEntry(ModuleId.PRIVACY, "隐私与安全", "隐藏 / 静默安装 / 设备策略", PrivilegeLevel.DEVICE_OWNER, Icons.Filled.Shield),
        ModuleEntry(ModuleId.TOOLS, "工具集", "终端 / 分身 / 备份 / 文件", PrivilegeLevel.NORMAL, Icons.Filled.Construction),
    )

    /** 底部导航「工具」页也直接复用；Build 图标供首页快捷入口 */
    val toolboxIcon: ImageVector = Icons.Filled.Build
}
