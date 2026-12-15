package com.xtoolbox.app.feature.monitor

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.ui.components.BlueHeader
import com.xtoolbox.app.ui.components.SectionHeader
import com.xtoolbox.app.ui.theme.BrandBlue
import com.xtoolbox.app.ui.theme.CapPartial

/**
 * 监控页（设备监控面板）：
 * 处理器（总体 + 每核）· GPU · 内部存储/正在运行/交换 · 电池（温度/电流/功耗）· 设备详情。
 * 帧率 / 全局帧率 / 温度卡片已按需求移除。
 */
@Composable
fun MonitorScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val viewModel: MonitorViewModel = viewModel()
    val cpu by viewModel.cpu.collectAsState()
    val storage by viewModel.storage.collectAsState()
    val mem by viewModel.mem.collectAsState()
    val swap by viewModel.swap.collectAsState()
    val gpu by viewModel.gpu.collectAsState()
    val cores by viewModel.cores.collectAsState()
    val battery by viewModel.battery.collectAsState()
    val assets by viewModel.assets.collectAsState()
    val slot by viewModel.slot.collectAsState()
    val buildDate by viewModel.buildDate.collectAsState()
    val rootLabel by viewModel.rootLabel.collectAsState()
    val moduleCount by viewModel.moduleCount.collectAsState()
    val screenRefreshRate by viewModel.screenRefreshRate.collectAsState()
    val marketName by viewModel.marketName.collectAsState()
    val securityPatch by viewModel.securityPatch.collectAsState()
    val systemVersion by viewModel.systemVersion.collectAsState()
    val baseband by viewModel.baseband.collectAsState()
    val kernel by viewModel.kernel.collectAsState()
    val imei by viewModel.imei.collectAsState()

    val activity = rememberActivity(context)
    DisposableEffect(activity) {
        activity?.let { viewModel.attach(it) }
        onDispose { viewModel.detach() }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BlueHeader(
                title = "性能监控",
                subtitle = "处理器 · GPU · 存储 · 电池 · 设备详情",
            )
        }

        // 处理器：总体占用 + 每核网格
        item {
            SectionHeader("处理器", rightText = cpu?.let { "CPU ${"%.0f".format(it)}%" }, modifier = Modifier.padding(horizontal = 16.dp))
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                    if (cores.isEmpty()) {
                        Text(
                            "读取受限（ShizukuX 授权后可读）",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    } else {
                        cores.chunked(4).forEach { rowCores ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rowCores.forEach { c ->
                                    MonitorCpuTile(
                                        index = c.index,
                                        pct = c.pct,
                                        cur = c.curMhz,
                                        range = c.rangeText,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(4 - rowCores.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

        // GPU
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                gpu?.name?.let { "GPU: $it" } ?: "GPU: --",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                gpu?.freqKHz?.let { "${(it / 1000).toInt()}MHz" } ?: "--",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            )
                            Text(
                                "负载 ${gpu?.loadPercent?.let { "$it%" } ?: "--"}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text("最后设定: 未设定", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "governor ${gpu?.governor ?: "--"}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "backend ${gpu?.backend ?: "--"}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                            )
                        }
                    }
                    if (gpu?.present != true) {
                        Text(
                            "GPU 数据需 ShizukuXX（Root）授权后显示",
                            fontSize = 10.sp,
                            color = CapPartial,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // 内部存储 / 正在运行 / 交换
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MonitorMetric("内部存储", storage?.let { gbText(it.first) }, storage?.let { "${gbText(it.first)}/${gbText(it.second)} ${(it.first * 100 / it.second).toInt()}%" })
                    MonitorMetric("正在运行", mem?.let { gbText(it.first) }, mem?.let { "${gbText(it.first)}/${gbText(it.second)} ${(it.first * 100 / it.second).toInt()}%" })
                    MonitorMetric("交换", swap?.let { gbText(it.first) }, swap?.let { "${gbText(it.first)}/${gbText(it.second)} ${(it.first * 100 / it.second).toInt()}%" })
                }
            }
        }

        // 电池（温度 / 电流 / 功耗，自首页移入）
        item {
            SectionHeader("电池", modifier = Modifier.padding(horizontal = 16.dp))
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    MonitorKvColumn("电量", battery?.levelPct?.let { "$it%" } ?: "--", Modifier.weight(1f))
                    MonitorKvColumn("温度", battery?.tempC?.let { "%.1f℃".format(it) } ?: "--", Modifier.weight(1f))
                    MonitorKvColumn("电流", battery?.currentMa?.let { "${it}mA" } ?: "--", Modifier.weight(1f))
                    MonitorKvColumn(
                        "功耗",
                        battery?.powerW?.let { "%.2fW".format(it) } ?: "--",
                        Modifier.weight(1f),
                        subtitle = battery?.charging?.let { if (it) "充电中" else "放电中" },
                    )
                }
            }
        }

        // 设备详情
        item {
            SectionHeader("设备详情", modifier = Modifier.padding(horizontal = 16.dp))
        }
        item {
            val a = assets
            var kvDetail by remember { mutableStateOf<Pair<String, String>?>(null) }
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (a != null) {
                        val showKv = { l: String, v: String -> kvDetail = l to v }
                        KvRow4("设备型号", a.model, "认证型号", marketName ?: "--", "代号", a.device, "插槽", slot ?: "--", onValueClick = showKv)
                        KvRow4("安卓版本", "安卓${a.androidVersion}", "SDK", "${a.sdkInt}", "安全补丁", securityPatch ?: "--", "刷新率", screenRefreshRate?.let { "%.0fHz".format(it) } ?: "--", onValueClick = showKv)
                        KvRow4("系统版本", systemVersion ?: "--", "基带版本", baseband ?: "--", "内核版本", kernel ?: "--", "IMEI", imei ?: "--", onValueClick = showKv)
                        KvRow4("ROOT授权", rootLabel ?: "--", "已开机", bootDurationLabel(), "模块数量", moduleCount?.toString() ?: "--", "系统发行", buildDate ?: "--", onValueClick = showKv)
                    } else {
                        Text("设备信息加载中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                }
            }
            kvDetail?.let { (l, v) ->
                KValueDialog(label = l, value = v, onDismiss = { kvDetail = null })
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("说明", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "处理器每核占用与频率、GPU 频率/负载、内部存储/正在运行/交换、电池温度/电流/功耗、设备详情均为实时采集刷新；" +
                            "存储总览与设备详情为低频采集（约 15s）。",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/** 从 Context 回溯 Activity（页面生命周期挂钩用） */
@Composable
private fun rememberActivity(context: android.content.Context): Activity? {
    return androidx.compose.runtime.remember(context) {
        var ctx: android.content.Context? = context
        while (ctx != null) {
            if (ctx is Activity) return@remember ctx
            ctx = if (ctx is android.content.ContextWrapper) ctx.baseContext else null
        }
        null
    }
}

/** 仪表盘行：左标签 + 进度条 + 右值（爱玩机内部存储式） */
@Composable
private fun MonitorMetric(label: String, usedText: String?, rightText: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.5.sp, modifier = Modifier.width(58.dp))
        val pct = runCatching {
            val parts = rightText.orEmpty().substringAfterLast(" ").removeSuffix("%").toFloat()
            parts / 100f
        }.getOrDefault(0f)
        LinearProgressIndicator(
            progress = { pct.coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = BrandBlue,
            trackColor = BrandBlue.copy(alpha = 0.14f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            rightText ?: "--",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(150.dp),
            maxLines = 1,
        )
    }
}

/** CPU 单核格：CpuN + 占用% + 当前频率 + 频率范围 */
@Composable
private fun MonitorCpuTile(index: Int, pct: Int?, cur: Int?, range: String?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Cpu$index", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        Text(
            pct?.let { "$it%" } ?: "--",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if ((pct ?: 0) >= 90) CapPartial else BrandBlue,
        )
        Text(cur?.let { "${it}MHz" } ?: "--", fontSize = 11.sp)
        Text(range ?: "--", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), maxLines = 1)
    }
}

/** 键值小格（上 label 下 value，值单行压缩；可点击查看完整内容） */
@Composable
private fun MonitorKv(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(
        modifier = modifier
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            Spacer(Modifier.height(1.dp))
            Text(
                "点击查看完整",
                fontSize = 8.5.sp,
                color = BrandBlue.copy(alpha = 0.55f),
            )
        }
    }
}

/** 键值完整内容弹窗：显示完整值 + 一键复制 */
@Composable
private fun KValueDialog(label: String, value: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(
                    value,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "点击「复制」可复制完整内容",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label, value))
                Toast.makeText(context, "已复制 $label", Toast.LENGTH_SHORT).show()
            }) { Text("复制") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

/** 居中键值列（上 label 下 value，电池卡用；可选 subtitle 状态标签） */
@Composable
private fun MonitorKvColumn(label: String, value: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = BrandBlue)
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 9.5.sp,
                color = if (subtitle == "充电中") Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            )
        }
    }
}

/** 4 列键值行（行列对齐；onValueClick 收到 标签->值，用于点击查看完整内容） */
@Composable
private fun KvRow4(
    l1: String, v1: String, l2: String, v2: String,
    l3: String, v3: String, l4: String, v4: String,
    onValueClick: ((String, String) -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        MonitorKv(l1, v1, Modifier.weight(1f), onClick = onValueClick?.let { { it(l1, v1) } })
        MonitorKv(l2, v2, Modifier.weight(1f), onClick = onValueClick?.let { { it(l2, v2) } })
        MonitorKv(l3, v3, Modifier.weight(1f), onClick = onValueClick?.let { { it(l3, v3) } })
        MonitorKv(l4, v4, Modifier.weight(1f), onClick = onValueClick?.let { { it(l4, v4) } })
    }
}

/** 开机时长标签 */
private fun bootDurationLabel(): String {
    val ms = android.os.SystemClock.elapsedRealtime()
    val h = ms / 3600_000
    val m = (ms % 3600_000) / 60_000
    val s = (ms % 60_000) / 1000
    return "${h}时${m}分${s}秒"
}

private fun gbText(bytes: Long): String = "%.2fG".format(bytes / 1024.0 / 1024.0 / 1024.0)
