package com.xtoolbox.app.feature.dhizuku

import android.app.Application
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
import com.xtoolbox.app.core.shell.DhizukuManager
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.launch

/**
 * ShizukuX 设备所有者借权页（P2-1）。
 * 只读展示：ShizukuX 服务状态 / DO Binder 可用性 / DO 借权状态，并给出原因与下一步。
 * 不发起任何授权动作（借权激活由 ShizukuX 侧完成，此处如实探测）。
 * 仅接受 ShizukuX 服务端（ShizukuXAuth），原版 Shizuku / 魔改分支 / 独立 Dhizuku 一律拒绝。
 */
class DhizukuViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: DhizukuManager = container.dhizukuManager
}

@Composable
fun DhizukuScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: DhizukuViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<com.xtoolbox.app.core.transaction.Outcome?>(null) }
    var state by remember { mutableStateOf<DhizukuManager.DhizukuState?>(null) }

    ModuleScaffold(title = "ShizukuX 借权", onBack = onBack, modifier = modifier) {
        Button(
            onClick = {
                scope.launch {
                    state = vm.manager.probe()
                    outcome = vm.manager.capabilityOutcome()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("探测借权能力") }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(8.dp))

        state?.let { s ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    StatusLine("ShizukuX 服务", s.shizukuReady)
                    StatusLine("DO Binder", s.dhizukuAvailable)
                    StatusLine("设备所有者借权", s.deviceOwnerActive)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "ShizukuX 将 shell 权限与设备所有者（Dhizuku 同款）能力集于一身。激活设备所有者后，" +
                    "X工具箱可执行 DeviceOwner 级操作（静默安装、应用隐藏、跨用户管理、读 IMEI）。\n\n" +
                    "使用前提：\n1. 系统安装的必须是 ShizukuX（专属鉴权，拒绝原版 Shizuku / 魔改分支 / 独立 Dhizuku）；\n" +
                    "2. 已在 ShizukuX 中授权本应用；\n3. 已在 ShizukuX 中激活设备所有者（DO）。\n\n" +
                    "未满足时本页如实显示原因，功能入口保持可用但会降级提示。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun StatusLine(label: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            if (ok) "可用" else "不可用",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}
