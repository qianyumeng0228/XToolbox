package com.xtoolbox.app.feature.autostart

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.xtoolbox.app.core.shell.AutoStartManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 自启分级页（P0-5）。
 * 输入包名 → 展示自启接收器清单 + 三档强度控制（禁止后台启动 / 限制后台执行 / 阻止通知与网络）。
 * 强度1 = 禁用接收器；强度2 = standby bucket restricted；强度3 = appops deny。均带反向回滚。
 */
class AutoStartViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: AutoStartManager = container.autoStartManager

    private val _pkg = androidx.compose.runtime.mutableStateOf("")
    val pkg = _pkg

    private val _receivers = androidx.compose.runtime.mutableStateOf<List<AutoStartManager.BootReceiver>>(emptyList())
    val receivers = _receivers

    fun setPackage(p: String) { _pkg.value = p.trim() }

    fun load() {
        viewModelScope.launch {
            _receivers.value = withContext(Dispatchers.IO) {
                if (_pkg.value.isBlank()) emptyList() else manager.listBootReceivers(_pkg.value)
            }
        }
    }
}

@Composable
fun AutoStartScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: AutoStartViewModel = viewModel()
    val pkg by vm.pkg
    val receivers by vm.receivers
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var strength1 by remember { mutableStateOf(false) }
    var strength2 by remember { mutableStateOf(false) }
    var strength3 by remember { mutableStateOf(false) }

    ModuleScaffold(title = "自启分级", onBack = onBack, modifier = modifier) {
        OutlinedTextField(
            value = pkg,
            onValueChange = vm::setPackage,
            label = { Text("输入包名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        androidx.compose.material3.Button(onClick = vm::load, modifier = Modifier.fillMaxWidth()) {
            Text("扫描自启接收器")
        }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)

        if (pkg.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            StrengthCard(
                title = AutoStartManager.Strength.BLOCK_BOOT,
                checked = strength1,
                onToggle = {
                    strength1 = it
                    scope.launch {
                        if (it) {
                            var ok = true
                            for (r in receivers) {
                                val res = vm.manager.disableReceiver(r)
                                outcome = res
                                if (!res.isSuccess) { ok = false; break }
                            }
                            if (ok) outcome = Outcome.Success("已禁用 ${receivers.size} 个自启接收器")
                        } else {
                            var ok = true
                            for (r in receivers) {
                                val res = vm.manager.enableReceiver(r)
                                outcome = res
                                if (!res.isSuccess) { ok = false; break }
                            }
                            if (ok) outcome = Outcome.Success("已恢复 ${receivers.size} 个接收器")
                        }
                        vm.load()
                    }
                },
            )
            StrengthCard(
                title = AutoStartManager.Strength.LIMIT_BG,
                checked = strength2,
                onToggle = {
                    strength2 = it
                    scope.launch { outcome = vm.manager.limitBackground(pkg, it) }
                },
            )
            StrengthCard(
                title = AutoStartManager.Strength.BLOCK_NET,
                checked = strength3,
                onToggle = {
                    strength3 = it
                    scope.launch { outcome = vm.manager.blockNotificationAndNet(pkg, it) }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "自启接收器（${receivers.size}）",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(4.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(receivers, key = { "${it.className}_${it.action}" }) { r ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.className.substringAfterLast('.'), fontWeight = FontWeight.Medium, fontSize = 12.5.sp)
                            Text(
                                "广播：${r.action.substringAfterLast('.')} · ${if (r.enabled) "启用" else "已禁用"}",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StrengthCard(
    title: AutoStartManager.Strength,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title.label, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                Text(title.desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            }
            Switch(checked = checked, onCheckedChange = onToggle)
        }
    }
}
