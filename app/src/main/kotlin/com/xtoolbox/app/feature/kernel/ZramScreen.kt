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
import androidx.compose.runtime.mutableIntStateOf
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
import com.xtoolbox.app.core.kernel.ZramManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 内存与 ZRAM 页（P1-2）。
 * ZRAM 大小 / 压缩算法 / swappiness / Swap 用量 + 重设二次确认（危险等级 L2，会短暂卡顿）。
 */
class ZramViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: ZramManager = container.zramManager

    private val _info = androidx.compose.runtime.mutableStateOf<ZramManager.ZramInfo?>(null)
    val info = _info

    fun refresh() {
        viewModelScope.launch {
            _info.value = withContext(Dispatchers.IO) { manager.probe() }
        }
    }
}

@Composable
fun ZramScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: ZramViewModel = viewModel()
    val info by vm.info
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var sizeMb by remember { mutableIntStateOf(2048) }
    var swappiness by remember { mutableFloatStateOf(60f) }
    var confirmResize by remember { mutableStateOf(false) }

    ModuleScaffold(title = "内存与 ZRAM", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        val present = info?.present == true
        if (!present) {
            Text(
                "未发现 ZRAM 设备（部分内核关闭 ZRAM，或使用 zram 大小不可调）。\n\n仍可调整 swappiness 参数。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("ZRAM 大小", (info?.disksizeKb?.div(1024))?.toString() ?: "--", "MB", Modifier.weight(1f))
                MetricTile("压缩算法", info?.compAlgorithm ?: "--", "", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("已用", info?.usedBytes?.let { (it / 1024 / 1024).toString() } ?: "--", "MB", Modifier.weight(1f))
                MetricTile("swappiness", info?.swappiness?.toString() ?: "--", "", Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("重设 ZRAM 大小", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text("危险等级 L2：重设期间系统可能短暂卡顿，请勿中断", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$sizeMb MB", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = sizeMb.toFloat(),
                        onValueChange = { sizeMb = it.toInt() },
                        valueRange = 256f..8192f,
                        steps = 30,
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    onClick = { confirmResize = true },
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                ) { Text("重设为 $sizeMb MB", fontSize = 12.sp) }
            }
        }

        Spacer(Modifier.height(10.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("swappiness（Swap 倾向，0-200）", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(
                    "越大越倾向使用 Swap。100 为内核默认；低内存设备建议 60-100。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${swappiness.toInt()}", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = swappiness,
                        onValueChange = { swappiness = it },
                        valueRange = 0f..200f,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { scope.launch { outcome = vm.manager.writeSwappiness(swappiness.toInt()) } },
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) { Text("应用", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { scope.launch { outcome = vm.manager.restore() } },
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) { Text("恢复默认", fontSize = 12.sp) }
                }
            }
        }
    }

    if (confirmResize) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmResize = false },
            title = { Text("确认重设 ZRAM？") },
            text = {
                Text(
                    "将 ZRAM 重设为 $sizeMb MB（当前 ${info?.disksizeKb?.div(1024) ?: "--"} MB）。\n\n" +
                        "重设期间系统可能短暂卡顿；压缩数据将保留。需 Root 权限。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmResize = false
                    scope.launch { outcome = vm.manager.resize(sizeMb) }
                }) { Text("确认重设") }
            },
            dismissButton = {
                TextButton(onClick = { confirmResize = false }) { Text("取消") }
            },
        )
    }
}
