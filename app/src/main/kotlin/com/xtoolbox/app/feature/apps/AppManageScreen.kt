package com.xtoolbox.app.feature.apps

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
import com.xtoolbox.app.core.apps.AppManageManager
import com.xtoolbox.app.core.apps.ArtCompileManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.launch

/**
 * 应用治理页（P2 补全：ART 编译 + 卸载 / 隐藏 / 降级安装）。
 * ART 编译：speed / speed-profile / verify + 恢复默认（§3.3 细项）。
 * 卸载 L3（数据不可逆）/ 隐藏 L2（可恢复）/ 降级安装 L3（签名校验失败拒绝）。
 */
class AppManageViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val art: ArtCompileManager = container.artCompileManager
    val manage: AppManageManager = container.appManageManager
}

@Composable
fun AppManageScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: AppManageViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var pkg by remember { mutableStateOf("") }
    var apkPath by remember { mutableStateOf("") }
    var confirmUninstall by remember { mutableStateOf(false) }
    var confirmDowngrade by remember { mutableStateOf(false) }

    ModuleScaffold(title = "应用治理", onBack = onBack, modifier = modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OutlinedTextField(
                value = pkg,
                onValueChange = { pkg = it.trim() },
                label = { Text("包名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutcomeBanner(outcome)
            Spacer(Modifier.height(8.dp))

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("ART 编译（§3.3）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "speed 全量 AOT（启动最快）/ speed-profile 按使用编译 / verify 仅校验。可恢复默认。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    )
                    Spacer(Modifier.height(8.dp))
                    ArtCompileManager.CompileMode.entries.forEach { mode ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        outcome = if (pkg.isBlank()) vm.art.compileAll(mode)
                                        else vm.art.compile(pkg, mode)
                                    }
                                },
                                enabled = pkg.isNotBlank() || mode == ArtCompileManager.CompileMode.SPEED,
                                modifier = Modifier.weight(1f).height(34.dp),
                            ) { Text(mode.label, fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { scope.launch { outcome = vm.art.reset(pkg.ifBlank { null }) } },
                                modifier = Modifier.weight(1f).height(34.dp),
                            ) { Text("恢复默认", fontSize = 12.sp) }
                        }
                    }
                    Text(
                        "提示：留空包名时「speed」按钮对全部应用编译。",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("卸载 / 隐藏", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "卸载（L3）删除应用数据不可逆；隐藏（L2）仅对当前用户禁用，可恢复。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { confirmUninstall = true },
                            enabled = pkg.isNotBlank(),
                            modifier = Modifier.weight(1f).height(36.dp),
                        ) { Text("卸载", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = { scope.launch { outcome = vm.manage.hide(pkg) } },
                            enabled = pkg.isNotBlank(),
                            modifier = Modifier.weight(1f).height(36.dp),
                        ) { Text("隐藏", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = { scope.launch { outcome = vm.manage.unhide(pkg) } },
                            enabled = pkg.isNotBlank(),
                            modifier = Modifier.weight(1f).height(36.dp),
                        ) { Text("恢复显示", fontSize = 12.sp) }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("降级安装（L3）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "需 APK 绝对路径（如 /sdcard/Download/app.apk）。显式 --downgrade，签名不一致拒绝。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = apkPath,
                        onValueChange = { apkPath = it },
                        label = { Text("APK 绝对路径") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { confirmDowngrade = true },
                        enabled = apkPath.isNotBlank() && pkg.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(36.dp),
                    ) { Text("降级安装", fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (confirmUninstall) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text("卸载 $pkg？") },
            text = { Text("危险等级 L3：卸载将删除该应用在用户 0 的全部数据，且不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    scope.launch { outcome = vm.manage.uninstall(pkg) }
                }) { Text("确认卸载") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = false }) { Text("取消") }
            },
        )
    }

    if (confirmDowngrade) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDowngrade = false },
            title = { Text("降级安装 $pkg？") },
            text = { Text("危险等级 L3：将覆盖现有版本为 APK 对应版本。签名不一致会被系统拒绝。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDowngrade = false
                    scope.launch { outcome = vm.manage.installDowngrade(apkPath, pkg) }
                }) { Text("确认安装") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDowngrade = false }) { Text("取消") }
            },
        )
    }
}
