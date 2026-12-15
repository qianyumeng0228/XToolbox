package com.xtoolbox.app.feature.components

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.shell.ComponentManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 组件管理页（P0-4）。
 * 输入包名 → 枚举组件（Activity/Service/Receiver/Provider）→ 启停 / 恢复默认。
 * 系统应用组件禁用标记高风险（L2），弹窗二次确认。
 */
class ComponentViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: ComponentManager = container.componentManager

    private val _pkg = androidx.compose.runtime.mutableStateOf("")
    val pkg = _pkg

    private val _components = androidx.compose.runtime.mutableStateOf<List<ComponentManager.ComponentInfo>>(emptyList())
    val components = _components

    private val _isSystem = androidx.compose.runtime.mutableStateOf(false)
    val isSystem = _isSystem

    fun setPackage(p: String) {
        _pkg.value = p.trim()
    }

    fun load() {
        viewModelScope.launch {
            _components.value = withContext(Dispatchers.IO) {
                val p = _pkg.value
                if (p.isBlank()) emptyList() else manager.listComponents(p)
            }
            _isSystem.value = runCatching {
                val ai = getApplication<Application>().packageManager.getApplicationInfo(_pkg.value, 0)
                (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            }.getOrDefault(false)
        }
    }

    val audit: com.xtoolbox.app.core.transaction.AuditLog
        get() = container.auditLog
}

@Composable
fun ComponentsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: ComponentViewModel = viewModel()
    val pkg by viewModel.pkg
    val components by viewModel.components
    val isSystem by viewModel.isSystem
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var confirm by remember { mutableStateOf<ComponentManager.ComponentInfo?>(null) }

    ModuleScaffold(title = "组件管理", onBack = onBack, modifier = modifier) {
        OutlinedTextField(
            value = pkg,
            onValueChange = viewModel::setPackage,
            label = { Text("输入包名（如 com.android.settings）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        androidx.compose.material3.Button(onClick = viewModel::load, modifier = Modifier.fillMaxWidth()) {
            Text("枚举组件")
        }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(4.dp))

        if (components.isEmpty()) {
            Text(
                "输入包名后枚举 Activity / Service / Receiver / Provider",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                fontSize = 13.sp,
            )
        } else {
            Text(
                "${components.size} 个组件${if (isSystem) " · 系统应用（高风险标注）" else ""}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(4.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(components, key = { it.className }) { comp ->
                    ComponentRow(
                        comp = comp,
                        highRisk = viewModel.manager.isHighRisk(comp, isSystem),
                        onDisable = {
                            if (viewModel.manager.isHighRisk(comp, isSystem)) confirm = comp
                            else scope.launch {
                                outcome = viewModel.manager.disableComponent(comp, isSystem)
                                viewModel.load()
                            }
                        },
                        onEnable = {
                            scope.launch {
                                outcome = viewModel.manager.enableComponent(comp)
                                viewModel.load()
                            }
                        },
                        onDefault = {
                            scope.launch {
                                outcome = viewModel.manager.restoreDefault(comp)
                                viewModel.load()
                            }
                        },
                    )
                }
            }
        }
    }

    confirm?.let { comp ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("禁用系统组件？") },
            text = {
                Text("${comp.fullName} 属于系统应用组件，禁用可能导致系统功能异常或卡开机。请确认。")
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val target = comp
                    confirm = null
                    scope.launch {
                        outcome = viewModel.manager.disableComponent(target, isSystem)
                        viewModel.load()
                    }
                }) { Text("仍要禁用") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirm = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ComponentRow(
    comp: ComponentManager.ComponentInfo,
    highRisk: Boolean,
    onDisable: () -> Unit,
    onEnable: () -> Unit,
    onDefault: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(comp.kind.label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.primary)
                    if (highRisk) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("高风险", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                Text(
                    comp.className.substringAfterLast('.'),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "状态：${if (comp.enabled) "启用" else "禁用"}${if (comp.hasIntentFilter) " · 有 Intent-Filter" else ""}",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                )
            }
            IconButton(onClick = onDisable, enabled = comp.enabled) {
                Icon(Icons.Filled.PowerOff, "禁用", tint = MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = onEnable, enabled = !comp.enabled) {
                Icon(Icons.Filled.Power, "启用", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onDefault) {
                Icon(Icons.Filled.RestartAlt, "恢复默认", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
    }
}
