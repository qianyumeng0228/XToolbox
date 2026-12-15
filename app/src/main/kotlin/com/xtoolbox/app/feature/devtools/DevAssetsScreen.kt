package com.xtoolbox.app.feature.devtools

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
import androidx.compose.material3.OutlinedButton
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
import com.xtoolbox.app.core.devtools.DevAssetsManager
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import kotlinx.coroutines.launch

/**
 * 设备资产页（§3.2 开发辅助：Build 全画像 / 传感器自检 / CPU 测速 / 存储测速，全部只读 L0）。
 */
class DevAssetsViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: DevAssetsManager = container.devAssetsManager
    private val _sensors = androidx.compose.runtime.mutableStateOf<List<Pair<String, String>>>(emptyList())
    val sensors = _sensors
    private val _benchmark = androidx.compose.runtime.mutableStateOf<Pair<Double, Pair<Double, Double>>?>(null)
    val benchmark = _benchmark
    private val _running = androidx.compose.runtime.mutableStateOf(false)
    val running = _running

    fun loadSensors() {
        viewModelScope.launch { _sensors.value = manager.sensors() }
    }

    fun runBenchmark() {
        viewModelScope.launch {
            _running.value = true
            val cpu = manager.cpuBenchmark()
            val storage = manager.storageBenchmark()
            _benchmark.value = cpu to storage
            _running.value = false
        }
    }
}

@Composable
fun DevAssetsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: DevAssetsViewModel = viewModel()
    val sensors by vm.sensors
    val benchmark by vm.benchmark
    val running by vm.running
    val scope = rememberCoroutineScope()
    val assets = remember { vm.manager.assets() }

    ModuleScaffold(title = "设备资产", onBack = onBack, modifier = modifier) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp)) {
                Text("设备画像", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                InfoRow("厂商 / 型号", "${assets.manufacturer} ${assets.model}")
                InfoRow("设备 / 主板", "${assets.device} / ${assets.board}")
                InfoRow("SoC", "${assets.socManufacturer} ${assets.socModel}")
                InfoRow("系统", "Android ${assets.androidVersion}（API ${assets.sdkInt}）")
                InfoRow("Build ID", assets.buildId)
                InfoRow("ABI", assets.abi)
                InfoRow("指纹", assets.fingerprint)
            }
        }

        Spacer(Modifier.height(10.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp)) {
                Text("性能自检（只读）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                benchmark?.let { (cpu, storage) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricTile("CPU 分", "%.1f".format(cpu), "", Modifier.weight(1f))
                        MetricTile("写速", "%.0f".format(storage.first), "MB/s", Modifier.weight(1f))
                        MetricTile("读速", "%.0f".format(storage.second), "MB/s", Modifier.weight(1f))
                    }
                } ?: Text(
                    "运行 CPU 素数筛（3 轮取优）与私有目录 32MB 读写测速。",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = vm::runBenchmark,
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                ) { Text(if (running) "测速中…" else "运行测速", fontSize = 12.sp) }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = vm::loadSensors,
                modifier = Modifier.weight(1f).height(34.dp),
            ) { Text("加载传感器列表", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { scope.launch { vm.loadSensors() } },
                modifier = Modifier.weight(1f).height(34.dp),
            ) { Text("刷新", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(4.dp))
        if (sensors.isEmpty()) {
            Text("传感器列表未加载。", fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                items(sensors) { (name, type) ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(type, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f))
                        Text(name, fontSize = 11.sp, modifier = Modifier.weight(2f),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.weight(1f))
        Text(value, fontSize = 11.sp, modifier = Modifier.weight(2f),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
    }
}
