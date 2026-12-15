package com.xtoolbox.app.feature.backup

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.backup.BackupManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * 备份还原页（P2-2）。
 * 输入包名备份（ab 格式，时间戳不可变）+ 备份清单 + 还原前校验（版本一致性，失败拒绝）。
 * 危险等级：还原 L2 二次确认；删除可撤销（移入回收目录）。
 */
class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: BackupManager = container.backupManager

    private val _backups = androidx.compose.runtime.mutableStateOf<List<BackupManager.BackupFile>>(emptyList())
    val backups = _backups

    fun refreshList() {
        _backups.value = manager.listBackups()
    }
}

@Composable
fun BackupScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: BackupViewModel = viewModel()
    val backups by vm.backups
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var pkg by remember { mutableStateOf("") }
    var confirmRestore by remember { mutableStateOf<BackupManager.BackupFile?>(null) }

    ModuleScaffold(title = "备份还原", onBack = onBack, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = pkg,
                onValueChange = { pkg = it.trim() },
                label = { Text("包名") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { scope.launch { outcome = vm.manager.backup(pkg) } },
                enabled = pkg.isNotBlank(),
            ) { Text("备份") }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "备份为 ab 格式并带时间戳（不可覆盖）。还原前自动校验包名与版本一致性，不匹配拒绝。",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        )
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("备份清单（${backups.size}）", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = vm::refreshList, modifier = Modifier.height(28.dp)) { Text("刷新", fontSize = 11.sp) }
        }
        Spacer(Modifier.height(6.dp))
        if (backups.isEmpty()) {
            Text(
                "暂无备份。输入包名后点击「备份」（需要 Root 或 ShizukuXX 授权）。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                fontSize = 12.5.sp,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(backups, key = { it.path }) { b ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(b.packageName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(b.time)) +
                                        " · ${b.sizeBytes / 1024} KB",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                )
                            }
                            OutlinedButton(
                                onClick = { confirmRestore = b },
                                modifier = Modifier.height(30.dp),
                            ) { Text("还原", fontSize = 11.sp) }
                            TextButton(
                                onClick = {
                                    outcome = vm.manager.deleteBackup(b)
                                    vm.refreshList()
                                },
                                modifier = Modifier.height(30.dp),
                            ) { Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                        }
                    }
                }
            }
        }
    }

    confirmRestore?.let { b ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("还原 ${b.packageName}？") },
            text = { Text("还原将覆盖该应用的现有数据（危险等级 L2）。还原前会校验版本一致性，不匹配将被拒绝。") },
            confirmButton = {
                TextButton(onClick = {
                    val target = b
                    confirmRestore = null
                    scope.launch {
                        outcome = vm.manager.restore(target)
                        vm.refreshList()
                    }
                }) { Text("确认还原") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = null }) { Text("取消") }
            },
        )
    }
}
