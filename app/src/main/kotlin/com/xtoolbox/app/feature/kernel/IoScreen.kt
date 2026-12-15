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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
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
import com.xtoolbox.app.core.kernel.IoSchedulerManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** IO 调度与 readahead 页（§3.1；L2 切换需确认） */
class IoViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: IoSchedulerManager = container.ioSchedulerManager
    private val _info = androidx.compose.runtime.mutableStateOf<IoSchedulerManager.IoInfo?>(null)
    val info = _info
    fun refresh() {
        viewModelScope.launch { _info.value = withContext(Dispatchers.IO) { manager.probe() } }
    }
}

@Composable
fun IoScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: IoViewModel = viewModel()
    val info by vm.info
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var raKb by remember { mutableFloatStateOf(512f) }
    var selected by remember { mutableStateOf<String?>(null) }

    ModuleScaffold(title = "IO 调度", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        val io = info
        if (io?.present != true) {
            Text(
                "未探测到 IO 调度器 / readahead 节点。通常需要 Root；部分内核未暴露。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
            return@ModuleScaffold
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("当前调度器", io.currentScheduler ?: "--", "", Modifier.weight(1f))
                MetricTile("readahead", io.readAheadKb?.toString() ?: "--", "KB", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("调度器切换（L2）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("写入前保存原值，回读不一致自动还原；重启恢复系统默认。", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        io.schedulers.forEach { s ->
                            FilterChip(
                                selected = selected == s || s == io.currentScheduler && selected == null,
                                onClick = { selected = s },
                                label = { Text(s, fontSize = 11.sp) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val s = selected
                            if (s != null) scope.launch { outcome = vm.manager.writeScheduler(s) }
                        },
                        enabled = selected != null,
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                    ) { Text("应用调度器", fontSize = 12.sp) }
                }
            }

            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("readahead（KB）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${raKb.toInt()} KB", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = raKb,
                            onValueChange = { raKb = it },
                            valueRange = 16f..2048f,
                            steps = 30,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedButton(
                        onClick = { scope.launch { outcome = vm.manager.writeReadAhead(raKb.toLong()) } },
                        modifier = Modifier.fillMaxWidth().height(32.dp),
                    ) { Text("应用 readahead", fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
