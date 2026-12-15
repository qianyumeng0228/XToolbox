package com.xtoolbox.app.feature.network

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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.xtoolbox.app.core.network.NetworkControlManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.launch

/**
 * 联网控制页（§3.2 网络与隐私：应用联网矩阵 + 免 Root 防火墙 + VPN 冲突检测）。
 */
class NetworkViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: NetworkControlManager = container.networkControlManager
    private val _vpn = androidx.compose.runtime.mutableStateOf<NetworkControlManager.VpnState?>(null)
    val vpn = _vpn
    private val _matrix = androidx.compose.runtime.mutableStateOf<List<NetworkControlManager.AppNetRule>>(emptyList())
    val matrix = _matrix
    private val _loading = androidx.compose.runtime.mutableStateOf(false)
    val loading = _loading

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _vpn.value = manager.detectVpn()
            _matrix.value = manager.netMatrix(80)
            _loading.value = false
        }
    }

    fun setInternet(pkg: String, enabled: Boolean, onDone: (Outcome) -> Unit) {
        viewModelScope.launch { onDone(manager.setInternetEnabled(pkg, enabled)) }
    }

    fun firewall(deny: Boolean, onDone: (Outcome) -> Unit) {
        viewModelScope.launch { onDone(manager.firewallAll(deny)) }
    }
}

@Composable
fun NetworkScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: NetworkViewModel = viewModel()
    val vpn by vm.vpn
    val matrix by vm.matrix
    val loading by vm.loading
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var confirmFirewall by remember { mutableStateOf<Boolean?>(null) }

    ModuleScaffold(title = "联网控制", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "加载中…" else "刷新")
        }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp)) {
                Text("VPN 冲突检测", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        vpn?.vpnActive == true -> "检测到活动 VPN：${vpn?.vpnName ?: vpn?.vpnPackage ?: "未知"}。\n防火墙（AppOps INTERNET deny）与 VPN 共存可能导致应用断网异常，建议关闭 VPN 后再操作。"
                        vpn == null -> "未检测（需要 ShizukuX 读取 dumpsys connectivity）。"
                        else -> "未检测到活动 VPN，可以安全操作。"
                    },
                    fontSize = 12.sp,
                    color = if (vpn?.vpnActive == true) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { confirmFirewall = true },
                modifier = Modifier.weight(1f).height(36.dp),
            ) { Text("一键断网", fontSize = 12.sp) }
            OutlinedButton(
                onClick = { vm.firewall(false) { outcome = it } },
                modifier = Modifier.weight(1f).height(36.dp),
            ) { Text("一键恢复联网", fontSize = 12.sp) }
        }
        Spacer(Modifier.height(6.dp))

        Text("用户应用联网矩阵（AppOps INTERNET）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        if (matrix.isEmpty()) {
            Text(
                "未加载到矩阵。需要 ShizukuX（或 Root）读取 appops；Android 12+ 支持 INTERNET 限制。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(420.dp)) {
                items(matrix) { r ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(r.packageName, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(if (r.internetAllowed) "允许" else "禁止", fontSize = 10.sp,
                                color = if (r.internetAllowed) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error)
                            Switch(
                                checked = r.internetAllowed,
                                onCheckedChange = { v ->
                                    vm.setInternet(r.packageName, v) { outcome = it }
                                    scope.launch { vm.refresh() }
                                },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    confirmFirewall?.let { deny ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmFirewall = null },
            title = { Text(if (deny) "一键断网？" else "恢复联网？") },
            text = {
                Text(
                    if (deny) {
                        "将对全部用户应用执行 appops INTERNET deny（免 Root 防火墙，L1 可整体恢复）。\n\n" +
                            "系统应用不受影响；VPN 冲突已在上方提示。"
                    } else {
                        "将全部用户应用恢复为 INTERNET allow。"
                    },
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val d = deny
                    confirmFirewall = null
                    vm.firewall(d) { outcome = it }
                }) { Text("确认") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmFirewall = null }) { Text("取消") }
            },
        )
    }
}
