package com.xtoolbox.app.feature.root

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
import com.xtoolbox.app.core.root.RootEcoManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.launch

/**
 * Root 生态页（§3.1 Root/Xposed 生态：Magisk / KernelSU / APatch 分别探测 + 模块启停）。
 * 分区刷写不做直接执行，仅引导说明（§1.1 / §6.3 刷写八步由用户侧工具完成）。
 */
class RootEcoViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: RootEcoManager = container.rootEcoManager
    private val _status = androidx.compose.runtime.mutableStateOf<RootEcoManager.RootStatus?>(null)
    val status = _status
    private val _modules = androidx.compose.runtime.mutableStateOf<List<RootEcoManager.Module>>(emptyList())
    val modules = _modules

    fun refresh() {
        viewModelScope.launch {
            _status.value = manager.probeFrameworks()
            _modules.value = manager.listModules()
        }
    }

    fun toggleModule(framework: String, dir: String, enabled: Boolean, onDone: (Outcome) -> Unit) {
        viewModelScope.launch { onDone(manager.setModuleEnabled(framework, dir, enabled)) }
    }
}

@Composable
fun RootEcoScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: RootEcoViewModel = viewModel()
    val status by vm.status
    val modules by vm.modules
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }

    ModuleScaffold(title = "Root 生态", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, modifier = Modifier.fillMaxWidth()) { Text("重新探测") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        status?.let { s ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("框架探测（分开判定，§6.2-16）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FrameworkChip("Magisk", s.magisk, s.magiskVersion, Modifier.weight(1f))
                        FrameworkChip("KernelSU", s.kernelSu, null, Modifier.weight(1f))
                        FrameworkChip("APatch", s.apatch, null, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "LSPosed：${if (s.lsposedInstalled) "已安装" else "未检测"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "提示：分区刷写（boot / init_boot / recovery）风险最高，本工具不直接执行刷写；\n" +
                            "如需刷机，请在 Magisk / TWRP 等专用工具中按「备份 → 下载匹配包 → 校验 → 刷写 → 验证」流程操作。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        Text("已装模块（module.prop 只读，启停为 disable 标记，L2）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        if (modules.isEmpty()) {
            Text(
                "未检测到模块目录（需要 Root 读 /data/adb；或以 KernelSU / APatch 授权的路径）。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                items(modules) { m ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(m.name ?: m.id, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "${m.framework} · v${m.version ?: "-"} · ${if (m.enabled) "启用" else "已禁用（重启生效）"}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                )
                                m.description?.let {
                                    Text(it, fontSize = 10.sp, maxLines = 2,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                                }
                            }
                            Switch(
                                checked = m.enabled,
                                onCheckedChange = { v ->
                                    vm.toggleModule(m.framework, m.dir, v) { outcome = it }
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
}

@Composable
private fun FrameworkChip(name: String, present: Boolean, version: String?, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        Text(
            if (present) "已检测${version?.let { " · $it" } ?: ""}" else "未检测",
            fontSize = 11.sp,
            color = if (present) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}
