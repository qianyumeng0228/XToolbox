package com.xtoolbox.app.feature.appops

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.shell.AppOpsManager
import com.xtoolbox.app.ui.components.PermissionBadge
import com.xtoolbox.app.ui.components.UpgradeGuideDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/**
 * AppOps 权限管理：选应用 → 查看/切换常用操作权限（允许/拒绝/忽略）。
 * 数据经 Shizuku shell 的 `appops` 命令读写。
 */
class AppOpsViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication<Application>() as XToolboxApp).container
    private val pm = app.packageManager
    val manager = AppOpsManager(container.shizukuClient)

    data class AppInfo(val label: String, val packageName: String, val isSystem: Boolean)

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected

    private val _ops = MutableStateFlow<Map<String, String>>(emptyMap()) // op -> mode
    val ops: StateFlow<Map<String, String>> = _ops

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    init { loadApps() }

    private fun loadApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val flags = PackageManager.MATCH_DISABLED_COMPONENTS
            val infos = if (android.os.Build.VERSION.SDK_INT >= 33) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(flags)
            }
            val collator = Collator.getInstance(Locale.CHINA)
            val list = infos.mapNotNull { ai -> toAppInfo(ai) }
                .sortedWith(compareBy(collator) { it.label })
            _apps.value = list
        }
    }

    private fun toAppInfo(ai: ApplicationInfo): AppInfo? {
        val label = try { ai.loadLabel(pm).toString() } catch (_: Throwable) { return null }
        return AppInfo(label, ai.packageName, (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
    }

    fun setQuery(q: String) { _query.value = q }

    fun filtered(): List<AppInfo> {
        val q = _query.value.trim().lowercase()
        if (q.isEmpty()) return _apps.value
        return _apps.value.filter { it.label.lowercase().contains(q) || it.packageName.contains(q) }
    }

    fun select(packageName: String) {
        _selected.value = packageName
        viewModelScope.launch {
            _busy.value = true
            val entries = manager.getOps(packageName)
            _ops.value = entries.associate { it.op to it.mode }
            _busy.value = false
        }
    }

    /** 返回应用列表 */
    fun back() {
        _selected.value = null
        _ops.value = emptyMap()
    }

    /**
     * 切换 allow ↔ ignore（关=忽略，而非显式拒绝）。
     * 写后回读验证：Android 13+ 的部分受限 op（如 CAMERA/MIC）在 shell 下
     * 只允许设为 allow/默认，deny/ignore 会静默失败，需回滚并提示。
     */
    fun toggle(packageName: String, op: String, currentMode: String, onError: (String) -> Unit) {
        val target = if (currentMode == "allow") "ignore" else "allow"
        viewModelScope.launch {
            _busy.value = true
            val res = manager.setOp(packageName, op, target)
            if (res.isSuccess) {
                val actual = manager.getOpMode(packageName, op)
                _busy.value = false
                if (actual == target) {
                    _ops.value = _ops.value + (op to actual)
                } else {
                    onError("系统未生效：${actual ?: "未知"}（Android 13+ 受限操作，需 Root 才能修改）")
                }
            } else {
                _busy.value = false
                onError("设置失败：${res.error ?: res.stderr.trim().ifEmpty { "未知错误" }}")
            }
        }
    }
}

@Composable
fun AppOpsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel: AppOpsViewModel = viewModel()
    val apps by viewModel.apps.collectAsState()
    val query by viewModel.query.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val ops by viewModel.ops.collectAsState()
    val busy by viewModel.busy.collectAsState()
    var showUpgrade by remember { mutableStateOf(false) }
    val commonOps = remember { viewModel.manager.commonOps }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "返回") }
            Text("AppOps 权限", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            PermissionBadge(PrivilegeLevel.SHIZUKU)
        }

        OutlinedTextField(
            value = query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("搜索应用") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selected == null) {
                items(viewModel.filtered(), key = { it.packageName }) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.select(app.packageName) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(app.label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (app.isSystem) {
                            Text("系统", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(8.dp))
                        }
                        Text("›", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                    }
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { viewModel.back() }, modifier = Modifier.padding(0.dp)) { Text("← 返回应用列表") }
                        Spacer(Modifier.weight(1f))
                        if (busy) Text("读取中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                }
                val pkg = selected
                if (pkg != null) {
                    val common = commonOps
                    items(common, key = { it }) { op ->
                        val mode = ops[op] ?: ""
                        if (mode.isNotEmpty()) {
                            OpRow(
                                op = op,
                                mode = mode,
                                enabled = !busy,
                                onToggle = { viewModel.toggle(pkg, op, mode) { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() } },
                            )
                        }
                    }
                    if (ops.isEmpty()) {
                        item {
                            Text(
                                "未读取到权限数据（appops get 无输出或权限不足）",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUpgrade) {
        UpgradeGuideDialog(
            needed = PrivilegeLevel.SHIZUKU,
            current = PrivilegeLevel.NORMAL,
            onDismiss = { showUpgrade = false },
        )
    }
}

@Composable
private fun OpRow(op: String, mode: String, enabled: Boolean, onToggle: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(op, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 13.sp)
                Text("当前：${mode}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            }
            Switch(
                checked = mode == "allow",
                onCheckedChange = { if (enabled) onToggle() },
                enabled = enabled,
            )
        }
    }
}
