package com.xtoolbox.app.feature.hosts

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.xtoolbox.app.core.net.HostsManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.launch

/**
 * hosts 管理页（P2-3）。
 * 读取/展示 hosts + 探测可写性 + 追加广告规则（校验 IP+域名格式）+ 恢复备份。
 * 与 VPN / 本地 DNS 排他关系在此明示（§6.2-19）。
 */
class HostsViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: HostsManager = container.hostsManager

    private val _info = androidx.compose.runtime.mutableStateOf<HostsManager.HostsInfo?>(null)
    val info = _info

    private val _content = androidx.compose.runtime.mutableStateOf("")
    val content = _content

    fun refresh() {
        viewModelScope.launch {
            _info.value = manager.probe()
            _content.value = manager.readHosts() ?: ""
        }
    }
}

@Composable
fun HostsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: HostsViewModel = viewModel()
    val info by vm.info
    val content by vm.content
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var entriesText by remember { mutableStateOf("") }
    var confirmReplace by remember { mutableStateOf(false) }

    ModuleScaffold(title = "hosts 管理", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("读取 hosts") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        info?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("行数", it.lineCount.toString(), "", Modifier.weight(1f))
                MetricTile("规则数", it.entryCount.toString(), "", Modifier.weight(1f))
                MetricTile("可写", if (it.writable) "是" else "否", "", Modifier.weight(1f))
            }
            if (!it.writable) {
                Text(
                    "hosts 不可写（需要 Root）。只读模式：可查看内容，不可修改。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp)) {
                Text("追加广告规则", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(
                    "每行一条：IP 空格 域名（如 0.0.0.0 ads.example.com）。写入前自动备份原 hosts。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = entriesText,
                    onValueChange = { entriesText = it },
                    label = { Text("规则（每行一条）") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val lines = entriesText.lineSequence().filter { it.isNotBlank() }.toList()
                            scope.launch {
                                outcome = vm.manager.appendEntries(lines)
                                vm.refresh()
                            }
                        },
                        enabled = info?.writable == true,
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) { Text("追加", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { confirmReplace = true },
                        enabled = info?.writable == true,
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) { Text("清空并写入", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { scope.launch { outcome = vm.manager.restoreBackup() } },
                        enabled = info?.writable == true,
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) { Text("恢复备份", fontSize = 12.sp) }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "排他提示：hosts 劫持与 VPN / 本地 DNS 应用（AdGuard 等）同时启用会互相干扰，建议只保留一种方案（§6.2-19）。",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
        )

        Spacer(Modifier.height(8.dp))
        Text("当前内容（${content.lines().size} 行）", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
        Spacer(Modifier.height(4.dp))
        if (content.isBlank()) {
            Text("无法读取（权限不足或文件为空）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        } else {
            Text(
                content.take(4000),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                fontSize = 10.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            )
        }
    }

    if (confirmReplace) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text("清空并写入 hosts？") },
            text = {
                Text(
                    "将用编辑框内容替换整个 hosts 文件（危险等级 L2）。\n\n" +
                        "写入前会自动备份当前 hosts 到 /data/local/tmp/hosts.bak，可随时恢复。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReplace = false
                    scope.launch {
                        outcome = vm.manager.replaceAll(entriesText)
                        vm.refresh()
                    }
                }) { Text("确认写入") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = false }) { Text("取消") }
            },
        )
    }
}
