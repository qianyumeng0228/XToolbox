package com.xtoolbox.app.feature.battery

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.battery.ChargeManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 充电控制页（P1-4）。
 * 电流/电压/功率/温度 + 停充开关 + 恢复默认。
 * 不支持的机芯（无保护节点）整块置灰并说明原因（Outcome.Unsupported）。
 */
class ChargeViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: ChargeManager = container.chargeManager

    private val _info = androidx.compose.runtime.mutableStateOf<ChargeManager.ChargeInfo?>(null)
    val info = _info

    fun refresh() {
        viewModelScope.launch {
            _info.value = withContext(Dispatchers.IO) { manager.probe() }
        }
    }
}

@Composable
fun ChargeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: ChargeViewModel = viewModel()
    val info by vm.info
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var stopCharging by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }

    ModuleScaffold(title = "充电控制", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        val batteryPresent = info?.batteryPresent == true
        if (!batteryPresent) {
            Text(
                "未读取到电池节点（部分内核禁用电源节点读取）。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
            return@ModuleScaffold
        }

        val voltageV = info?.voltageMv?.let { it / 1000.0 }
        val powerW = if (info?.currentMa != null && voltageV != null) {
            (info!!.currentMa!! / 1000.0) * voltageV
        } else null

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile("电流", info?.currentMa?.toString() ?: "--", "mA", Modifier.weight(1f))
            MetricTile("电压", voltageV?.let { "%.2f".format(it) } ?: "--", "V", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile("功率", powerW?.let { "%.2f".format(it) } ?: "--", "W", Modifier.weight(1f))
            MetricTile("温度", info?.tempC?.let { "%.1f".format(it) } ?: "--", "°C", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("电量", fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("${info?.capacityPct ?: "--"}%", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }

        // 停充控制：不支持时整块置灰
        val supported = info?.chargeLimitNode != null
        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (supported) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            ),
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("充电保护（停充）", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text(
                            if (supported)
                                "节点：${info!!.chargeLimitNode} · 当前值 ${info!!.chargeLimitValue}"
                            else
                                "本机芯不支持停充节点，控制不可用",
                            fontSize = 11.sp,
                            color = if (supported) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.error,
                        )
                    }
                    Switch(
                        checked = stopCharging,
                        onCheckedChange = { on ->
                            if (supported) {
                                stopCharging = on
                                if (on) confirmStop = true
                                else scope.launch { outcome = vm.manager.setChargeEnabled(true) }
                            }
                        },
                        enabled = supported,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { scope.launch { outcome = vm.manager.restoreDefault() } },
                    enabled = supported,
                    modifier = Modifier.fillMaxWidth().height(34.dp),
                ) { Text("恢复默认（充电开启）", fontSize = 12.sp) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "注：停充功能依赖厂商电源节点（batt_slate_mode / store_mode 等），不同机芯命名差异大；" +
                "未识别到节点即视为不支持。",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
        )
    }

    if (confirmStop) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmStop = false; stopCharging = false },
            title = { Text("停止充电？") },
            text = { Text("停止充电后电量将不再上升（插着线也只耗不充）。可随时重新开启或恢复默认。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    scope.launch { outcome = vm.manager.setChargeEnabled(false) }
                }) { Text("停止充电") }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false; stopCharging = false }) { Text("取消") }
            },
        )
    }
}
