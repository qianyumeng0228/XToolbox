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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.kernel.CpuFreqManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * CPU 调频页（P1-1）。
 * Cluster 分组卡片：频点滑块 + governor + 预设四档 + 温度/电量保护显示。
 * 保护条件（§6.3）：温度 > 70°C 或电量 < 20% 拒绝提频。危险等级 L2：预设与写频需二次确认。
 */
class CpuFreqViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: CpuFreqManager = container.cpuFreqManager

    private val _clusters = androidx.compose.runtime.mutableStateOf<List<CpuFreqManager.ClusterInfo>>(emptyList())
    val clusters = _clusters

    private val _temperature = androidx.compose.runtime.mutableStateOf<Double?>(null)
    val temperature = _temperature

    private val _battery = androidx.compose.runtime.mutableStateOf<Int?>(null)
    val battery = _battery

    fun refresh() {
        viewModelScope.launch {
            _clusters.value = withContext(Dispatchers.IO) { manager.probeClusters() }
            _temperature.value = manager.readTemperature()
            _battery.value = manager.readBatteryPct()
        }
    }
}

@Composable
fun CpuFreqScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: CpuFreqViewModel = viewModel()
    val clusters by vm.clusters
    val temperature by vm.temperature
    val battery by vm.battery
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var confirmPreset by remember { mutableStateOf<Pair<CpuFreqManager.ClusterInfo, CpuFreqManager.Preset>?>(null) }

    ModuleScaffold(title = "CPU 调频", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile("温度", temperature?.let { "%.1f".format(it) } ?: "--", "°C", Modifier.weight(1f))
            MetricTile("电量", battery?.toString() ?: "--", "%", Modifier.weight(1f))
        }
        if (temperature != null && temperature!! > 70.0) {
            Text(
                "温度超限（>70°C），提频被保护拦截",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (battery != null && battery!! < 20) {
            Text(
                "电量过低（<20%），提频被保护拦截",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        if (clusters.isEmpty()) {
            Text(
                "未探测到可调频节点。\n\n通常需要：\n· Root 或 ShizukuX + 内核允许调频\n· 内核 sysfs 暴露 scaling_* 节点",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(clusters) { i, cluster ->
                    ClusterCard(
                        cluster = cluster,
                        onWrite = { target -> scope.launch { outcome = vm.manager.writeFrequency(cluster, target) } },
                        onGovernor = { gov -> scope.launch { outcome = vm.manager.writeGovernor(cluster, gov) } },
                        onPreset = { preset -> confirmPreset = cluster to preset },
                    )
                }
            }
        }
    }

    confirmPreset?.let { (cluster, preset) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmPreset = null },
            title = { Text("应用 ${preset.label} 预设？") },
            text = { Text("将对 Cluster${cluster.index} 设置 ${preset.desc}（危险等级 L2）。如温度/电量越界将被保护拦截。") },
            confirmButton = {
                TextButton(onClick = {
                    val (c, p) = confirmPreset!!
                    confirmPreset = null
                    scope.launch { outcome = vm.manager.applyPreset(c, p) }
                }) { Text("应用") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPreset = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ClusterCard(
    cluster: CpuFreqManager.ClusterInfo,
    onWrite: (Long) -> Unit,
    onGovernor: (String) -> Unit,
    onPreset: (CpuFreqManager.Preset) -> Unit,
) {
    var sliderFrac by remember(cluster.index) {
        mutableFloatStateOf(
            if (cluster.availableFreqs.size > 1) {
                val idx = cluster.availableFreqs.indexOf(cluster.curFreq).coerceAtLeast(0)
                idx.toFloat() / (cluster.availableFreqs.size - 1)
            } else 0f
        )
    }
    val maxIdx = (cluster.availableFreqs.size - 1).coerceAtLeast(0)
    val targetFreq = if (cluster.availableFreqs.isNotEmpty()) {
        cluster.availableFreqs[(sliderFrac * maxIdx).toInt().coerceIn(0, maxIdx)]
    } else cluster.maxFreq

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cluster ${cluster.index}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    "当前 ${cluster.curFreq / 1000} MHz · min ${cluster.minFreq / 1000} · max ${cluster.maxFreq / 1000}",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text("governor：${cluster.governor}", fontSize = 12.sp)
            if (cluster.availableGovernors.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    cluster.availableGovernors.take(4).forEach { gov ->
                        OutlinedButton(
                            onClick = { onGovernor(gov) },
                            modifier = Modifier.height(28.dp),
                        ) { Text(gov, fontSize = 10.sp) }
                    }
                }
            }
            if (cluster.availableFreqs.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "目标频点：${targetFreq / 1000} MHz",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Slider(
                    value = sliderFrac,
                    onValueChange = { sliderFrac = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onWrite(targetFreq) },
                    modifier = Modifier.fillMaxWidth().height(34.dp),
                ) { Text("应用频点", fontSize = 12.sp) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                CpuFreqManager.Preset.entries.forEach { preset ->
                    OutlinedButton(
                        onClick = { onPreset(preset) },
                        modifier = Modifier.weight(1f).height(32.dp),
                    ) { Text(preset.label, fontSize = 11.sp) }
                }
            }
        }
    }
}
