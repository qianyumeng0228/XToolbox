package com.xtoolbox.app.feature.mizone

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.mizone.MiZoneManager
import com.xtoolbox.app.core.mizone.MiZoneState
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import com.xtoolbox.app.ui.components.PermissionBadge
import com.xtoolbox.app.ui.components.SectionHeader
import com.xtoolbox.app.ui.components.UpgradeGuideDialog
import com.xtoolbox.app.ui.theme.BrandBlue
import kotlinx.coroutines.launch

/** 复刻 MIUI 定制工具「MI专区」：分区结构与功能项名称与截图一致。 */
class MiZoneViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val mi: MiZoneManager = container.miZoneManager
    suspend fun currentPrivilege(): PrivilegeLevel = container.router.detectMaxPrivilege()
}

/** 弹窗类型 */
private sealed interface MiDialog {
    data class VolumeSteps(val current: Int?) : MiDialog
    data class NotifCount(val current: Int?) : MiDialog
    data class ClockStyle(val current: Int?) : MiDialog
    data class MemoryExt(val current: Int?) : MiDialog
    data class RefreshRate(val current: Float?) : MiDialog
    data class HomeLayout(val current: String?) : MiDialog
    data class MiuiVersion(val current: String?) : MiDialog
    data class RestoreList(val items: List<Pair<String, String>>) : MiDialog
    data class Info(val title: String, val body: String) : MiDialog
}

/** MI 专区主页面（蓝白 + 浅粉卡片，分区与截图一致） */
@Composable
fun MiZoneScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: MiZoneViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var state by remember { mutableStateOf<MiZoneState?>(null) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var dialog by remember { mutableStateOf<MiDialog?>(null) }
    var upgradeFor by remember { mutableStateOf<PrivilegeLevel?>(null) }
    var currentLevel by remember { mutableStateOf<PrivilegeLevel?>(null) }

    fun refresh() {
        scope.launch { state = vm.mi.probe() }
    }
    LaunchedEffect(Unit) { state = vm.mi.probe() }

    /** 使用功能前检查权限：不足则弹 ShizukuX 授权引导，不执行；足够才执行并回读刷新 */
    fun runPrivileged(needed: PrivilegeLevel, block: suspend () -> Outcome) {
        scope.launch {
            val current = vm.currentPrivilege()
            currentLevel = current
            if (!current.satisfies(needed)) {
                upgradeFor = needed
                return@launch
            }
            outcome = block()
            state = vm.mi.probe()
        }
    }

    ModuleScaffold(title = "MI专区", onBack = onBack, modifier = modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0F5)),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("MIUI 个性化插件增强", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "复刻「MI专区」功能入口。浏览无需授权，使用功能时按需获取 ShizukuX 授权；" +
                            "需系统框架 Hook 的功能（安装器自定义、劫持设置注入、主题大法等）给出环境说明。",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { refresh() }, modifier = Modifier.fillMaxWidth().height(34.dp)) {
                        Text("重新探测", fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            OutcomeBanner(outcome)
            Spacer(Modifier.height(4.dp))

            val s = state

            // ===== 个性化插件增强 =====
            SectionHeader("个性化插件增强")
            MiInfoItem("MIUI高级设置", "劫持MIUI设置注入本应用", PrivilegeLevel.NORMAL) {
                dialog = MiDialog.Info(
                    "MIUI高级设置",
                    "劫持 MIUI 设置页注入本应用入口，需 LSPosed 框架 + 系统框架 Hook。\n\n" +
                        "X工具箱 为独立应用架构，无法注入系统设置页；可在「模块」页配合 Xposed 模块使用。"
                )
            }
            MiInfoItem("MIUI安装器自定义", "作用域：应用包管理组件", PrivilegeLevel.NORMAL) {
                dialog = MiDialog.Info(
                    "MIUI安装器自定义",
                    "修改 MIUI 应用包管理组件（PackageInstaller）行为，需 LSPosed Hook 或修改系统 APK。\n\n" +
                        "X工具箱 提供应用治理（卸载/隐藏/降级），安装器层面的自定义需 Xposed 环境。"
                )
            }
            MiInfoItem("盘古补丁", "修复因magisk挂载导致nfc等核心功能丢失", PrivilegeLevel.ROOT) {
                dialog = MiDialog.Info(
                    "盘古补丁",
                    "Magisk 对 /odm、/vendor 等分区挂载可能导致 NFC 等核心功能失效（avc denied）。\n\n" +
                        "修复途径：调整 Magisk 模块挂载、或安装「盘古」类挂载修复模块（需 ROOT + Magisk/KSU 环境）。"
                )
            }
            MiSwitchItem(
                "开启隐藏极致模式", "获得更好的性能表现，系统支持的话，开发者设置里面可见",
                PrivilegeLevel.SHIZUKU, s?.ultraPowerHidden,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setUltraPowerMode(on) } }
            MiSwitchItem(
                "隐藏小白条", "隐藏全面屏手势提示线",
                PrivilegeLevel.SHIZUKU, s?.forceFsgNavBar,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setHiddenGestureBar(on) } }
            MiValueItem(
                "通知栏图标个数", "摄像头在中间可能会被限制",
                PrivilegeLevel.SHIZUKU, s?.notificationIconCount?.toString() ?: "--",
            ) { dialog = MiDialog.NotifCount(s?.notificationIconCount) }
            MiSwitchItem(
                "桌面应用预加载", "桌面预加载应用，加快常用应用启动",
                PrivilegeLevel.SHIZUKU, s?.homePreload,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setHomePreload(on) } }
            MiValueItem(
                "自定义MIUI版本", "修改版本号显示（重启失效）",
                PrivilegeLevel.ROOT, s?.miuiVersion?.takeIf { it.isNotBlank() } ?: "--",
            ) { dialog = MiDialog.MiuiVersion(s?.miuiVersion) }
            MiInfoItem("MIUI游戏助手", "设置应用强制小窗模式", PrivilegeLevel.NORMAL) {
                val ok = runCatching {
                    context.startActivity(
                        Intent().setClassName("com.miui.securitycenter", "com.miui.gamebooster.GameBoosterActivity")
                    )
                    true
                }.getOrDefault(false)
                if (!ok) {
                    dialog = MiDialog.Info(
                        "MIUI游戏助手",
                        "未找到游戏加速入口。可在 设置-特色功能-游戏加速 中手动开启；\n\n" +
                            "强制小窗属游戏工具箱能力，需系统游戏加速服务支持。"
                    )
                }
            }
            MiInfoItem("MIUI应用修改器", "使用主题大法修改应用图标与名称", PrivilegeLevel.ROOT) {
                dialog = MiDialog.Info(
                    "MIUI应用修改器",
                    "「主题大法」：编写主题 .miz 文件（含应用图标/名称覆盖）并写入 /data/system/theme（root）。\n\n" +
                        "需 ROOT 操作系统主题目录，实现复杂度高，建议配合主题工具使用。"
                )
            }

            // ===== MIUI资源下载 =====
            SectionHeader("MIUI资源下载")
            MiNavItem("当前ROM包链接获取", "当前设备 ROM 包下载链接", PrivilegeLevel.NORMAL) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://web.vip.miui.com/page/info/mio/mio/homePage"))) }
            }
            MiNavItem("历史/国际/国内ROM/其他版本下载", "ROM 仓库聚合", PrivilegeLevel.NORMAL) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://xiaomirom.com"))) }
            }

            // ===== 桌面设置 =====
            SectionHeader("桌面设置")
            MiValueItem(
                "桌面布局", "桌面布局排列支持3x9-7x9",
                PrivilegeLevel.SHIZUKU, s?.homeLayout?.takeIf { it.isNotBlank() } ?: "--",
            ) { dialog = MiDialog.HomeLayout(s?.homeLayout) }

            // ===== 状态栏调整 =====
            SectionHeader("状态栏调整")
            MiValueItem(
                "时钟风格", "支持农历星期 / 农历 / 星期 / 默认时钟风格切换",
                PrivilegeLevel.SHIZUKU, clockStyleLabel(s?.clockStyle),
            ) { dialog = MiDialog.ClockStyle(s?.clockStyle) }

            // ===== 主题设置 =====
            SectionHeader("主题设置")
            MiInfoItem("主题导入", "更强大的主题导入，媲美主题破解", PrivilegeLevel.ROOT) {
                dialog = MiDialog.Info(
                    "主题导入",
                    "导入第三方 .miz 主题到 /data/system/theme 并应用（root）。\n\n" +
                        "「主题破解」类能力依赖对主题验签的 Hook（LSPosed），X工具箱 无法在应用层绕过主题校验。"
                )
            }

            // ===== 特殊服务 =====
            SectionHeader("特殊服务")
            MiSwitchItem(
                "管理系统开屏广告", "移除/?系统自带开屏广告",
                PrivilegeLevel.SHIZUKU, s?.bootAdOff,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setBootAd(on) } }
            MiValueItem(
                "屏幕刷新率", "接管系统的屏幕刷新率",
                PrivilegeLevel.SHIZUKU, s?.peakRate?.let { "${it}Hz" } ?: "默认",
            ) { dialog = MiDialog.RefreshRate(s?.peakRate) }
            MiInfoItem("去除浏览器下载推荐", "去除下载自带浏览器apk时老是提供验证", PrivilegeLevel.NORMAL) {
                val ok = runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("miui://browser")))
                    true
                }.getOrDefault(false)
                if (!ok) {
                    dialog = MiDialog.Info(
                        "去除浏览器下载推荐",
                        "浏览器下载验证为自带浏览器的下载安全提示。\n\n" +
                            "可在 浏览器-设置-下载管理 中关闭安全验证，或使用系统应用管理停用浏览器组件。"
                    )
                }
            }
            MiSwitchItem(
                "USB安装提示", "关闭/打开USB安装提示",
                PrivilegeLevel.SHIZUKU, s?.installNonMarket,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setUsbInstallPrompt(on) } }
            MiSwitchItem(
                "oaid管理", "类似于安卓ID",
                PrivilegeLevel.SHIZUKU, s?.oaidEnabled,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setOaid(on) } }
            MiSwitchItem(
                "干掉Analytics", "干掉MIUI自带的分析工具，减少耗电",
                PrivilegeLevel.ROOT, s?.analyticsDisabled,
            ) { on -> runPrivileged(PrivilegeLevel.ROOT) { vm.mi.setAnalytics(on) } }
            MiValueItem(
                "预装系统找回", "找回丢失的系统预装软件",
                PrivilegeLevel.ROOT, "--",
            ) {
                runPrivileged(PrivilegeLevel.ROOT) {
                    val items = vm.mi.restorableSystemPackages()
                    dialog = if (items.isEmpty()) {
                        MiDialog.Info("预装系统找回", "未发现可找回的预装系统包（当前系统包均已安装）。")
                    } else {
                        MiDialog.RestoreList(items)
                    }
                    Outcome.Success("")
                }
            }
            MiSwitchItem(
                "深色模式列表设置解锁", "让当前隐藏的应用列表也支持设置深色模式",
                PrivilegeLevel.SHIZUKU, s?.darkModeUnlock,
            ) { on -> runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setDarkModeUnlock(on) } }
            MiInfoItem("小米计步", "娱乐就好，请勿非法薅羊毛牟利", PrivilegeLevel.NORMAL) {
                dialog = MiDialog.Info(
                    "小米计步",
                    "复刻入口：模拟步数数据娱乐使用。\n\n" +
                        "请遵守平台规则，勿用于非法薅羊毛牟利。X工具箱 不实现步数伪造。"
                )
            }
            MiValueItem(
                "媒体音量阶数调阶", "部分MIUI系统无效",
                PrivilegeLevel.SHIZUKU, s?.volumeSteps?.toString() ?: "--",
            ) { dialog = MiDialog.VolumeSteps(s?.volumeSteps) }
            MiValueItem(
                "内存扩展大小", "当前设定大小：${s?.memoryExtensionGb?.let { "${it} GB" } ?: "--"}",
                PrivilegeLevel.SHIZUKU, s?.memoryExtensionGb?.let { "${it}GB" } ?: "关闭",
            ) { dialog = MiDialog.MemoryExt(s?.memoryExtensionGb) }

            Spacer(Modifier.height(16.dp))
        }
    }

    // ===== 弹窗 =====
    when (val d = dialog) {
        is MiDialog.VolumeSteps -> {
            var text by remember(d) { mutableStateOf(d.current?.toString() ?: "15") }
            NumberDialog("媒体音量阶数调阶", "1-100，部分MIUI系统无效", text, "应用",
                onConfirm = { v ->
                    val n = v.toIntOrNull()
                    if (n != null) {
                        runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setVolumeSteps(n) }
                        dialog = null
                    } else {
                        outcome = Outcome.Rejected("请输入 1-100 的数字", "BAD_FORMAT")
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.NotifCount -> {
            var text by remember(d) { mutableStateOf(d.current?.toString() ?: "3") }
            NumberDialog("通知栏图标个数", "0-6 个，摄像头在中间可能会被限制", text, "应用",
                onConfirm = { v ->
                    val n = v.toIntOrNull()
                    if (n != null) {
                        runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setNotificationIconCount(n) }
                        dialog = null
                    } else {
                        outcome = Outcome.Rejected("请输入 0-6 的数字", "BAD_FORMAT")
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.ClockStyle -> {
            val options = listOf("0 默认" to 0, "1 农历" to 1, "2 星期" to 2, "3 农历+星期" to 3)
            ChoiceDialog("时钟风格", options.map { it.first }, d.current ?: 0,
                onConfirm = { idx ->
                    runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setClockStyle(options[idx].second) }
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.MemoryExt -> {
            val options = listOf("关闭(0GB)" to 0, "2GB" to 2, "3GB" to 3, "4GB" to 4, "6GB" to 6, "8GB" to 8, "12GB" to 12, "16GB" to 16)
            ChoiceDialog("内存扩展大小", options.map { it.first }, d.current ?: 0,
                onConfirm = { idx ->
                    runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setMemoryExtension(options[idx].second) }
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.RefreshRate -> {
            val options = listOf("默认(还原)" to 0f, "60Hz" to 60f, "90Hz" to 90f, "120Hz" to 120f, "144Hz" to 144f)
            ChoiceDialog("屏幕刷新率", options.map { it.first }, options.indexOfFirst { it.second == d.current }.coerceAtLeast(0),
                onConfirm = { idx ->
                    val hz = options[idx].second
                    runPrivileged(PrivilegeLevel.SHIZUKU) {
                        if (hz == 0f) vm.mi.restoreRefreshRate() else vm.mi.setPeakRate(hz)
                    }
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.HomeLayout -> {
            var text by remember(d) { mutableStateOf(d.current ?: "4x6") }
            NumberDialog("桌面布局", "支持 3x9-7x9（如 4x6 / 5x7），需 MiuiHome 支持", text, "应用",
                onConfirm = { v ->
                    val parts = v.lowercase().split("x")
                    if (parts.size == 2) {
                        val cols = parts[0].toIntOrNull()
                        val rows = parts[1].toIntOrNull()
                        if (cols != null && rows != null) {
                            runPrivileged(PrivilegeLevel.SHIZUKU) { vm.mi.setHomeLayout(cols, rows) }
                            dialog = null
                            return@NumberDialog
                        }
                    }
                    outcome = Outcome.Rejected("布局格式错误：$v（示例 4x6）", "BAD_FORMAT")
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.MiuiVersion -> {
            var text by remember(d) { mutableStateOf(d.current ?: "") }
            NumberDialog("自定义MIUI版本", "修改版本号显示（root，重启失效），如 MIUI 15.0", text, "设置",
                onConfirm = { v ->
                    runPrivileged(PrivilegeLevel.ROOT) { vm.mi.setMiuiVersion(v) }
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
        is MiDialog.RestoreList -> {
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("预装系统找回（${d.items.size}）") },
                text = {
                    LazyColumn(Modifier.height(360.dp)) {
                        items(d.items) { (pkg, label) ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    runPrivileged(PrivilegeLevel.ROOT) { vm.mi.restorePackage(pkg) }
                                    dialog = null
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(pkg, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                    Text("点击找回", fontSize = 10.sp, color = BrandBlue)
                                }
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = null }) { Text("关闭") } },
            )
        }
        is MiDialog.Info -> {
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(d.title) },
                text = { Text(d.body, fontSize = 13.sp) },
                confirmButton = { TextButton(onClick = { dialog = null }) { Text("知道了") } },
            )
        }
        null -> Unit
    }

    // 使用功能时权限不足 → ShizukuX 授权引导
    val needed = upgradeFor
    if (needed != null) {
        UpgradeGuideDialog(
            needed = needed,
            current = currentLevel ?: PrivilegeLevel.NORMAL,
            onDismiss = { upgradeFor = null },
        )
    }
}

private fun clockStyleLabel(style: Int?): String = when (style) {
    0 -> "默认"
    1 -> "农历"
    2 -> "星期"
    3 -> "农历+星期"
    else -> "--"
}

// ================= 列表项组件（浅粉卡片，复刻 MI专区 风格） =================

@Composable
private fun MiCardContainer(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF6FA)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun MiTitleDesc(
    title: String,
    desc: String,
    badge: PrivilegeLevel,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            PermissionBadge(badge)
        }
        Spacer(Modifier.height(2.dp))
        Text(desc, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), maxLines = 2)
    }
}

@Composable
private fun MiSwitchItem(
    title: String,
    desc: String,
    badge: PrivilegeLevel,
    value: Boolean?,
    onToggle: (Boolean) -> Unit,
) {
    MiCardContainer {
        MiTitleDesc(title, desc, badge, Modifier.weight(1f))
        Switch(
            checked = value ?: false,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(checkedTrackColor = BrandBlue),
        )
    }
}

@Composable
private fun MiValueItem(
    title: String,
    desc: String,
    badge: PrivilegeLevel,
    value: String,
    onClick: () -> Unit,
) {
    MiCardContainer {
        MiTitleDesc(title, desc, badge, Modifier.weight(1f))
        Row(
            Modifier.clickable(onClick = onClick).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, fontSize = 12.sp, color = BrandBlue, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(2.dp))
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                tint = BrandBlue.copy(alpha = 0.5f), modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun MiInfoItem(title: String, desc: String, badge: PrivilegeLevel, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF6FA)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            MiTitleDesc(title, desc, badge, Modifier.weight(1f))
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun MiNavItem(title: String, desc: String, badge: PrivilegeLevel, onClick: () -> Unit) {
    MiInfoItem(title, desc, badge, onClick)
}

/** 数字/文本输入弹窗 */
@Composable
private fun NumberDialog(
    title: String,
    hint: String,
    initial: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(hint, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) }) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 档位选择弹窗 */
@Composable
private fun ChoiceDialog(
    title: String,
    options: List<String>,
    selected: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var sel by remember { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                options.forEachIndexed { idx, label ->
                    Row(
                        Modifier.fillMaxWidth().clickable { sel = idx }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            fontSize = 13.sp,
                            color = if (idx == sel) BrandBlue else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (idx == sel) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (idx == sel) {
                            Text("✓", color = BrandBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(sel) }) { Text("应用") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
