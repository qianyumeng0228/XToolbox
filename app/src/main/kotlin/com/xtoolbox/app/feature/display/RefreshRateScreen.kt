package com.xtoolbox.app.feature.display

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.display.RefreshRateManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 帧率会话页（P1-3）。
 * 全局 peak/min 刷新率 + 10 秒确认倒计时（超时自动还原）+ 应用级覆盖支持提示。
 */
class RefreshRateViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: RefreshRateManager = container.refreshRateManager

    private val _state = androidx.compose.runtime.mutableStateOf<RefreshRateManager.RefreshRateState?>(null)
    val state = _state

    fun refresh() {
        viewModelScope.launch { _state.value = manager.probe() }
    }
}

@Composable
fun RefreshRateScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: RefreshRateViewModel = viewModel()
    val state by vm.state
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var peakText by remember { mutableStateOf("") }
    var minText by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var pendingAction by remember { mutableStateOf<String?>(null) }

    ModuleScaffold(title = "帧率会话", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile("峰值刷新率", state?.peakRate?.let { "%.0f".format(it) } ?: "--", "Hz", Modifier.weight(1f))
            MetricTile("最小刷新率", state?.minRate?.let { "%.0f".format(it) } ?: "--", "Hz", Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("本机型应用级覆盖支持", fontSize = 12.sp, modifier = Modifier.weight(1f))
            Switch(checked = state?.appOverrideSupported == true, onCheckedChange = null, enabled = false)
        }
        Text(
            if (state?.appOverrideSupported == true)
                "支持按应用锁定刷新率（厂商私有机制）"
            else
                "不支持应用级锁定，仅能调整全局档位（MIUI/部分厂商可用）",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        )
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("全局刷新率档位", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(
                    "写入后 10 秒内未确认将自动还原原值（防误触）。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = peakText,
                    onValueChange = { peakText = it },
                    label = { Text("峰值 Hz（如 120）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = minText,
                    onValueChange = { minText = it },
                    label = { Text("最小 Hz（如 60）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))

                if (countdown > 0) {
                    Text(
                        "$countdown 秒后自动还原原值…",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val peak = peakText.toFloatOrNull()
                            val min = minText.toFloatOrNull()
                            pendingAction = "应用"
                            scope.launch {
                                val r1 = if (peak != null) vm.manager.writePeak(peak) else null
                                val r2 = if (min != null) vm.manager.writeMin(min) else null
                                outcome = when {
                                    r1 != null && !r1.isSuccess -> r1
                                    r2 != null && !r2.isSuccess -> r2
                                    else -> Outcome.Success("已写入（10 秒确认）")
                                }
                                countdown = 10
                                while (countdown > 0) {
                                    delay(1000)
                                    countdown--
                                }
                                // 超时自动还原
                                vm.manager.restoreDefaults()
                                outcome = Outcome.Unverified("超时未确认，已自动还原默认", rolledBack = true)
                                pendingAction = null
                                vm.refresh()
                            }
                        },
                        enabled = countdown == 0,
                        modifier = Modifier.weight(1f).height(36.dp),
                    ) { Text("应用（10 秒确认）", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                outcome = vm.manager.restoreDefaults()
                                vm.refresh()
                            }
                        },
                        modifier = Modifier.weight(1f).height(36.dp),
                    ) { Text("立即还原", fontSize = 12.sp) }
                }

                if (pendingAction != null && countdown > 0) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        scope.launch {
                            outcome = vm.manager.restoreDefaults()
                            countdown = 0
                            pendingAction = null
                            vm.refresh()
                        }
                    }) { Text("立即确认并保留", color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
    }
}
