package com.xtoolbox.app.feature.tools

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.ui.components.BlueHeader
import com.xtoolbox.app.ui.components.PlayTile
import com.xtoolbox.app.ui.components.PermissionBadge
import com.xtoolbox.app.ui.components.SectionHeader
import com.xtoolbox.app.ui.theme.BrandBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 爱玩机功能卡片：名称与布局与爱玩机一致，actionIndex 绑定 XToolbox 现有入口（-1 = 待绑定） */
private data class Entry(
    val title: String,          // 爱玩机卡片名称（保持一致）
    val subtitle: String,       // 功能说明（用户后续自行修改）
    val minPrivilege: PrivilegeLevel,
    val icon: ImageVector,
    val actionIndex: Int,
)

private data class Group(
    val title: String,
    val rightText: String?,
    val entries: List<Entry>,
)

private val groups: List<Group> = listOf(
    Group("MI专区", null, listOf(
        Entry("MI专区", "MIUI 定制 / 插件增强", PrivilegeLevel.SHIZUKU, Icons.Filled.PhoneAndroid, 27),
    )),
    Group("监控辅助", null, listOf(
        Entry("情景模式", "规则自动化 + 定时", PrivilegeLevel.SHIZUKU, Icons.Filled.AutoAwesome, 6),
        Entry("监控辅助", "FPS / 温度 / CPU", PrivilegeLevel.NORMAL, Icons.Filled.BarChart, 26),
    )),
    Group("框架管理专区", null, listOf(
        Entry("Magisk专区", "Magisk / KSU / APatch 模块", PrivilegeLevel.ROOT, Icons.Filled.Star, 19),
        Entry("Xposed专区", "应用治理 / 模块管理", PrivilegeLevel.SHIZUKU, Icons.Filled.Security, 13),
    )),
    Group("主功能", "所有应用：待统计", listOf(
        Entry("设备详情", "设备画像 / 资产信息", PrivilegeLevel.NORMAL, Icons.Filled.PhoneAndroid, 20),
        Entry("界面显示调节", "刷新率档位 / 分辨率", PrivilegeLevel.SHIZUKU, Icons.Filled.BarChart, 4),
        Entry("系统相关", "分辨率 / DPI / 动画", PrivilegeLevel.SHIZUKU, Icons.Filled.Settings, 10),
        Entry("电池管理", "停充 / 限流 / 保护", PrivilegeLevel.ROOT, Icons.Filled.BatteryChargingFull, 5),
        Entry("应用管理", "列表 / 冻结 / 权限", PrivilegeLevel.NORMAL, Icons.Filled.ToggleOn, 22),
        Entry("应用相关", "卸载 / 隐藏 / 降级", PrivilegeLevel.SHIZUKU, Icons.Filled.Info, 13),
        Entry("处理器", "Cluster 频点 / 预设", PrivilegeLevel.ROOT, Icons.Filled.Storage, 2),
        Entry("文件与媒体", "缓存回收站 / 大文件", PrivilegeLevel.ROOT, Icons.Filled.Storage, 17),
        Entry("通信相关", "AppOps 矩阵 / 防火墙", PrivilegeLevel.SHIZUKU, Icons.Filled.Lock, 18),
    )),
    Group("快捷功能", null, listOf(
        Entry("创建快捷方式", "悬浮窗 / 全局指标", PrivilegeLevel.NORMAL, Icons.Filled.CheckCircle, 21),
        Entry("我的收藏", "（待绑定）", PrivilegeLevel.NORMAL, Icons.Filled.Star, -1),
    )),
    Group("更多", null, listOf(
        Entry("一个终端", "Shell 执行环境", PrivilegeLevel.SHIZUKU, Icons.Filled.Build, 25),
        Entry("附加工具箱", "日志与崩溃捕获", PrivilegeLevel.SHIZUKU, Icons.Filled.Refresh, 24),
    )),
    Group("刷机相关", null, listOf(
        Entry("刷机工具箱", "应用数据 ab 备份", PrivilegeLevel.ROOT, Icons.Filled.Backup, 8),
        Entry("ROM工坊", "软重启 / Recovery / EDL", PrivilegeLevel.ROOT, Icons.Filled.Refresh, 11),
        Entry("OTG相关", "（待绑定）", PrivilegeLevel.NORMAL, Icons.Filled.Storage, -1),
    )),
)

/** X 工具箱扩展（爱玩机无对应卡片、XToolbox 自有的功能入口，用户可自行删改） */
private val extensionGroups: List<Group> = listOf(
    Group("X 工具箱扩展", "自有功能", listOf(
        Entry("组件管理", "组件启停", PrivilegeLevel.SHIZUKU, Icons.Filled.ToggleOn, 0),
        Entry("自启分级", "三档拦截后台自启", PrivilegeLevel.SHIZUKU, Icons.Filled.AutoAwesome, 1),
        Entry("内存ZRAM", "Swap / swappiness", PrivilegeLevel.ROOT, Icons.Filled.SwapVert, 3),
        Entry("GPU调频", "频率 / governor / 负载", PrivilegeLevel.ROOT, Icons.Filled.Build, 14),
        Entry("IO调度", "调度器 / readahead", PrivilegeLevel.ROOT, Icons.AutoMirrored.Filled.ArrowForward, 15),
        Entry("ART编译", "speed / verify / 重置", PrivilegeLevel.SHIZUKU, Icons.Filled.CheckCircle, 12),
        Entry("温控", "热源映射 / 冷却档位", PrivilegeLevel.NORMAL, Icons.Filled.Warning, 16),
        Entry("hosts管理", "广告拦截 / 规则", PrivilegeLevel.ROOT, Icons.Filled.Dns, 9),
        Entry("ShizukuX借权", "设备所有者能力", PrivilegeLevel.DEVICE_OWNER, Icons.Filled.Security, 7),
    )),
)

/**
 * 工具页（复刻爱玩机工具箱导航页布局与名称）：
 * 蓝色横幅 + 分区双列功能卡 + 免ROOT进阶专区横幅 + 刷机相关 + X工具箱扩展。
 */
@Composable
fun ToolsScreen(
    onOpenApps: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenMonitor: () -> Unit,
    onOpenLogcat: () -> Unit,
    onOpenCapability: () -> Unit,
    onOpenComponents: () -> Unit,
    onOpenAutoStart: () -> Unit,
    onOpenCpuFreq: () -> Unit,
    onOpenZram: () -> Unit,
    onOpenRefreshRate: () -> Unit,
    onOpenCharge: () -> Unit,
    onOpenScene: () -> Unit,
    onOpenDhizuku: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenHosts: () -> Unit,
    onOpenSystemTune: () -> Unit,
    onOpenReboot: () -> Unit,
    onOpenArtCompile: () -> Unit,
    onOpenAppManage: () -> Unit,
    onOpenGpu: () -> Unit,
    onOpenIoSched: () -> Unit,
    onOpenThermal: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenRootEco: () -> Unit,
    onOpenDevAssets: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenMiZone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var currentLevel by remember { mutableStateOf<PrivilegeLevel?>(null) }
    var maxLabel by remember { mutableStateOf<String?>(null) }
    var appCount by remember { mutableStateOf<Int?>(null) }

    val routeActions: List<() -> Unit> = listOf(
        onOpenComponents, onOpenAutoStart, onOpenCpuFreq, onOpenZram,
        onOpenRefreshRate, onOpenCharge, onOpenScene, onOpenDhizuku,
        onOpenBackup, onOpenHosts, onOpenSystemTune, onOpenReboot,
        onOpenArtCompile, onOpenAppManage, onOpenGpu, onOpenIoSched,
        onOpenThermal, onOpenStorage, onOpenNetwork, onOpenRootEco,
        onOpenDevAssets, onOpenOverlay,
        onOpenApps, onOpenCapability, onOpenLogcat, onOpenTerminal, onOpenMonitor,
        onOpenMiZone,
    )

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val container = (context.applicationContext as XToolboxApp).container
            currentLevel = container.router.detectMaxPrivilege()
            maxLabel = currentLevel?.label
            appCount = runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getInstalledApplications(0).size
            }.getOrNull()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            BlueHeader(
                title = "X工具箱",
                subtitle = maxLabel?.let { "当前权限：$it · 免 Root 优先" } ?: "免 Root 优先的系统治理中枢",
            )
        }

        groups.forEach { group ->
            item {
                SectionHeader(
                    title = group.title,
                    rightText = if (group.title == "主功能" && appCount != null) "所有应用：$appCount" else group.rightText,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            group.entries.chunked(2).forEach { row ->
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { entry ->
                            PlayTile(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                icon = entry.icon,
                                badge = {
                                    Spacer(Modifier.height(2.dp))
                                    PermissionBadge(entry.minPrivilege)
                                },
                                onClick = {
                                    // 入口不设权限门槛：可先进入浏览，使用对应功能时再引导授权
                                    if (entry.actionIndex in routeActions.indices) {
                                        routeActions[entry.actionIndex].invoke()
                                    } else {
                                        Toast.makeText(context, "${entry.title}：功能接入中，可自行绑定", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 免ROOT进阶专区（横幅）
        item {
            SectionHeader("免ROOT进阶专区", modifier = Modifier.padding(horizontal = 16.dp))
        }
        item {
            Card(
                onClick = { onOpenCapability() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                colors = CardDefaults.cardColors(containerColor = BrandBlue),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(34.dp).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("免ROOT进阶专区", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color.White)
                        Text(
                            "13 项免 Root 能力探测 · ShizukuX 优先",
                            fontSize = 11.sp,
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // X 工具箱扩展
        extensionGroups.forEach { group ->
            item {
                SectionHeader(
                    title = group.title,
                    rightText = group.rightText,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            group.entries.chunked(2).forEach { row ->
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { entry ->
                            PlayTile(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                icon = entry.icon,
                                badge = {
                                    Spacer(Modifier.height(2.dp))
                                    PermissionBadge(entry.minPrivilege)
                                },
                                onClick = {
                                    routeActions[entry.actionIndex].invoke()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}
