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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.xtoolbox.app.core.kernel.GpuManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** GPU 调频页（§3.1：GPU 频率 / governor / 负载；不支持机型整块置灰） */
class GpuViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: GpuManager = container.gpuManager
    private val _info = androidx.compose.runtime.mutableStateOf<GpuManager.GpuInfo?>(null)
    val info = _info
    fun refresh() {
        viewModelScope.launch {
            _info.value = withContext(Dispatchers.IO) { manager.probe() }
        }
    }
}

@Composable
fun GpuScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: GpuViewModel = viewModel()
    val info by vm.info
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var freqText by remember { mutableStateOf("") }
    var govText by remember { mutableStateOf("") }

    ModuleScaffold(title = "GPU 调频", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        val gpu = info
        if (gpu?.present != true) {
            Text(
                "未探测到 GPU 节点（kgsl / devfreq / mali 均不可读）。\n\n" +
                    "通常需要 Root 才能写入 GPU 频率；部分机型不暴露节点。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
            return@ModuleScaffold
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile("频率", gpu.freqKHz?.let { (it / 1000).toString() } ?: "--", "MHz", Modifier.weight(1f))
            MetricTile("负载", gpu.loadPercent?.toString() ?: "--", "%", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp)) {
                Text("后端：${gpu.backend} · governor：${gpu.governor ?: "未暴露"}", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = freqText,
                    onValueChange = { freqText = it },
                    label = { Text("频率 kHz（如 500000 = 500MHz）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = govText,
                    onValueChange = { govText = it },
                    label = { Text("governor（如 performance / powersave）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val f = freqText.toLongOrNull()
                            if (f != null) scope.launch { outcome = vm.manager.writeFrequency(f) }
                        },
                        modifier = Modifier.weight(1f).height(36.dp),
                    ) { Text("写频率", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            if (govText.isNotBlank()) scope.launch { outcome = vm.manager.writeGovernor(govText.trim()) }
                        },
                        modifier = Modifier.weight(1f).height(36.dp),
                    ) { Text("写 governor", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { scope.launch { outcome = vm.manager.restore() } },
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                ) { Text("恢复默认（重启还原）", fontSize = 12.sp) }
            }
        }
    }
}
