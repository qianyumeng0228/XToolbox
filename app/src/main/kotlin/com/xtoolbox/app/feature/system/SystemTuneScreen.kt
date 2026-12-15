package com.xtoolbox.app.feature.system

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.system.RebootManager
import com.xtoolbox.app.core.system.SystemTuneManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 系统微调页（§5.2 系统微调：分辨率 / DPI / 动画倍率 / 开发者选项入口 + 高级重启分级）。
 * 分辨率 / DPI 修改后 10 秒确认倒计时，超时自动 reset（§6.3 显示·倒计时回滚）。
 * 高级重启按危险等级分级（L2 / L3），L3 需二次确认并阅读风险说明。
 */
class SystemTuneViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val tune: SystemTuneManager = container.systemTuneManager
    val reboot: RebootManager = container.rebootManager
}

@Composable
fun SystemTuneScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SystemTuneViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var state by remember { mutableStateOf<SystemTuneManager.TuneState?>(null) }
    var countdown by remember { mutableStateOf(0) }
    var pending by remember { mutableStateOf<String?>(null) }

    // 分辨率 / DPI 输入
    var wText by remember { mutableStateOf("") }
    var hText by remember { mutableStateOf("") }
    var densityText by remember { mutableStateOf("") }
    var animScale by remember { mutableFloatStateOf(1f) }
    // 高级重启
    var confirmReboot by remember { mutableStateOf<RebootManager.RebootMode?>(null) }

    fun refresh() {
        scope.launch { state = vm.tune.probe() }
    }

    ModuleScaffold(title = "系统微调", onBack = onBack, modifier = modifier) {
        Button(onClick = { refresh() }, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            state?.let { s ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile("分辨率", s.resolution ?: "--", "", Modifier.weight(1f))
                    MetricTile("DPI", s.density?.toString() ?: "--", "", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile("SELinux", s.selinux ?: "--", "", Modifier.weight(1f))
                    MetricTile("动画", s.animatorScale?.toString() ?: "--", "x", Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(10.dp))

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("分辨率 / DPI", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "修改后 10 秒确认，超时自动还原（危险等级 L2）。可致黑屏，请谨慎。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = wText,
                            onValueChange = { wText = it },
                            label = { Text("宽 px") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = hText,
                            onValueChange = { hText = it },
                            label = { Text("高 px") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = densityText,
                        onValueChange = { densityText = it },
                        label = { Text("DPI（120-640）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (countdown > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "$countdown 秒后自动还原…",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            pending = "tune"
                            scope.launch {
                                val w = wText.toIntOrNull()
                                val h = hText.toIntOrNull()
                                val d = densityText.toIntOrNull()
                                val r1 = if (w != null && h != null) vm.tune.setResolution(w, h) else null
                                val r2 = if (d != null) vm.tune.setDensity(d) else null
                                outcome = when {
                                    r1 != null && !r1.isSuccess -> r1
                                    r2 != null && !r2.isSuccess -> r2
                                    else -> Outcome.Success("已写入，10 秒确认")
                                }
                                countdown = 10
                                while (countdown > 0) {
                                    delay(1000)
                                    countdown--
                                }
                                vm.tune.resetResolution()
                                vm.tune.resetDensity()
                                outcome = Outcome.Unverified("超时未确认，分辨率 / DPI 已自动还原", rolledBack = true)
                                pending = null
                                refresh()
                            }
                        },
                        enabled = countdown == 0,
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                    ) { Text("应用（10 秒确认）", fontSize = 12.sp) }
                    if (pending == "tune" && countdown > 0) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = {
                            scope.launch {
                                outcome = Outcome.Success("已确认保留当前分辨率 / DPI")
                                countdown = 0
                                pending = null
                            }
                        }) { Text("立即确认并保留", color = MaterialTheme.colorScheme.primary) }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                outcome = vm.tune.resetResolution()
                                refresh()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(32.dp),
                    ) { Text("立即还原分辨率 / DPI", fontSize = 12.sp) }
                }
            }

            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("动画倍率", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("0 关闭动画（流畅）/ 0.5 标准 / 1 默认；写前保存原值可还原", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${"%.1f".format(animScale)}x", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = animScale,
                            onValueChange = { animScale = it },
                            valueRange = 0f..2f,
                            steps = 3,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Button(
                        onClick = { scope.launch { outcome = vm.tune.setAnimationScales(animScale) } },
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                    ) { Text("应用动画倍率", fontSize = 12.sp) }
                }
            }

            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("开发者选项与系统入口", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                        },
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                    ) { Text("打开开发者选项", fontSize = 12.sp) }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } },
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                    ) { Text("打开系统设置", fontSize = 12.sp) }
                }
            }

            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("高级重启（分级）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "L2 普通确认；L3 需阅读风险说明。EDL 仅引导入口，不承诺救砖（§1.1 修正）。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(6.dp))
                    RebootManager.RebootMode.entries.forEach { mode ->
                        OutlinedButton(
                            onClick = { confirmReboot = mode },
                            modifier = Modifier.fillMaxWidth().height(32.dp).padding(top = 2.dp),
                        ) {
                            Text(
                                "${mode.label}（L${mode.dangerLevel}）",
                                fontSize = 12.sp,
                                color = if (mode.dangerLevel >= 3) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    confirmReboot?.let { mode ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmReboot = null },
            title = { Text("执行${mode.label}？") },
            text = {
                Text(
                    if (mode.dangerLevel >= 3) {
                        "${mode.desc}\n\n危险等级 L3：请确认已保存所有工作。设备将立即重启。\nEDL 模式依赖 bootloader 状态，仅提供引导，不承诺救砖。"
                    } else {
                        "${mode.desc}\n\n设备将立即重启，请确认已保存工作。"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val m = mode
                    confirmReboot = null
                    scope.launch { outcome = vm.reboot.execute(m) }
                }) { Text("确认执行") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReboot = null }) { Text("取消") }
            },
        )
    }
}
