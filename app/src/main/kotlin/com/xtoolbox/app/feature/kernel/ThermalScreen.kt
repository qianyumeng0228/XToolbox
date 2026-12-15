package com.xtoolbox.app.feature.kernel

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.kernel.ThermalManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 温控页（§3.3：zone→type 映射 + 冷却设备档位；映射不明标「不确定」不估算） */
class ThermalViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: ThermalManager = container.thermalManager
    private val _zones = androidx.compose.runtime.mutableStateOf<List<ThermalManager.ThermalZone>>(emptyList())
    val zones = _zones
    private val _cooling = androidx.compose.runtime.mutableStateOf<List<ThermalManager.CoolingDevice>>(emptyList())
    val cooling = _cooling
    fun refresh() {
        viewModelScope.launch {
            _zones.value = withContext(Dispatchers.IO) { manager.probeZones() }
            _cooling.value = manager.probeCooling()
        }
    }
}

@Composable
fun ThermalScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: ThermalViewModel = viewModel()
    val zones by vm.zones
    val cooling by vm.cooling
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var targetState by remember { mutableStateOf("") }
    var targetIndex by remember { mutableStateOf(0) }

    ModuleScaffold(title = "温控", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        if (zones.isEmpty() && cooling.isEmpty()) {
            Text(
                "未探测到 thermal_zone / cooling_device（只读枚举需要系统暴露节点）。\n\n" +
                    "部分设备 /srv/class/thermal 不可读；本页不会伪造热源映射。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
            return@ModuleScaffold
        }

        Text("热源映射（zone → type，映射不明标记为不确定，§3.3）",
            fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().height(260.dp)) {
            items(zones) { z ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (z.mapped) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.errorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("zone${z.index}", fontWeight = FontWeight.Medium, fontSize = 12.sp)
                        Text(z.tempC?.let { "%.1f℃".format(it) } ?: "--", fontSize = 12.sp)
                        Text(
                            "${z.type ?: "无 type"} → ${z.sourceHint}",
                            fontSize = 11.sp,
                            color = if (z.mapped) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("冷却设备（抑制档位）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().height(180.dp)) {
            items(cooling) { c ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("cd${c.index}", fontWeight = FontWeight.Medium, fontSize = 12.sp)
                        Text("${c.curState ?: "-"}/${c.maxState ?: "-"}", fontSize = 12.sp)
                        Text(c.type ?: "未知", fontSize = 11.sp, modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        Text(if (c.writable) "可写" else "只读", fontSize = 10.sp,
                            color = if (c.writable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        val writable = cooling.firstOrNull { it.writable }
        if (writable != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = targetState,
                    onValueChange = { targetState = it },
                    label = { Text("档位（0-${writable.maxState}）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val s = targetState.toIntOrNull()
                        if (s != null) scope.launch { outcome = vm.manager.writeCoolingState(targetIndex, s) }
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text("应用档位", fontSize = 12.sp) }
            }
            Text("仅可写设备开放。写入前保存原值，回读不一致自动还原。", fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
        }
        Spacer(Modifier.height(12.dp))
    }
}
