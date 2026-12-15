package com.xtoolbox.app.feature.scene

import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.scene.SceneEngine
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 场景引擎页（P1-5 + §3.1 场景自动化增强）。
 * 规则列表（优先级 + 最后写入胜出）+ 新建规则 + 试运行 + 紧急停用 + 定时触发 + 导入导出。
 * 定时规则：应用存活期间每 30 秒检查一次（UI 明示限制）；前台应用触发需 UsageStats 授权。
 */
class SceneViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val engine: SceneEngine = container.sceneEngine

    /** 是否有 UsageStats 授权（前台应用触发前提） */
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        val mode = if (android.os.Build.VERSION.SDK_INT >= 29) {
            appOps.unsafeCheckOpNoThrow(
                "android:get_usage_stats",
                android.os.Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                "android:get_usage_stats",
                android.os.Process.myUid(),
                context.packageName,
            )
        }
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    /** 当前前台包名（UsageStats 最近前台事件） */
    fun foregroundPackage(context: Context): String? {
        if (!hasUsageAccess(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val start = end - 60_000
        val events = usm.queryEvents(start, end)
        var result: String? = null
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                result = e.packageName
            }
        }
        return result
    }

    /** 定时触发主循环：每 30 秒检查 HH:mm 命中并执行 */
    fun startTimeLoop(onExecuted: (Outcome) -> Unit) {
        viewModelScope.launch {
            while (true) {
                val hm = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                val rule = engine.matchTime(hm)
                if (rule != null) {
                    onExecuted(engine.execute(rule))
                }
                delay(30_000)
            }
        }
    }
}

@Composable
fun SceneScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SceneViewModel = viewModel()
    val rules by vm.engine.rules.collectAsState()
    val emergencyStop by vm.engine.emergencyStop.collectAsState()
    val lastExecuted by vm.engine.lastExecuted.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var showNew by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var triggerPkg by remember { mutableStateOf("") }
    var triggerTime by remember { mutableStateOf("") }
    var actionType by remember { mutableStateOf(SceneEngine.ActionType.CPU_PRESET) }
    var actionValue by remember { mutableStateOf("性能") }
    var priority by remember { mutableIntStateOf(5) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var dryRunResult by remember { mutableStateOf<String?>(null) }
    var showIo by remember { mutableStateOf(false) }
    var ioText by remember { mutableStateOf("") }
    var ioMode by remember { mutableStateOf(true) }  // true=导出

    // 自动触发主循环：定时（HH:mm）+ 前台应用包名（需 UsageStats 授权）
    LaunchedEffect(Unit) {
        vm.startTimeLoop { outcome = it }
        while (true) {
            val fg = vm.foregroundPackage(context)
            if (fg != null) {
                val rule = vm.engine.matchForeground(fg)
                if (rule != null) {
                    outcome = vm.engine.execute(rule)
                }
            }
            kotlinx.coroutines.delay(10_000)
        }
    }

    ModuleScaffold(title = "场景引擎", onBack = onBack, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("紧急停用", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("开启后全部规则立即失效（不会执行任何动作）", fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            }
            Switch(
                checked = emergencyStop,
                onCheckedChange = { vm.engine.setEmergencyStop(it) },
            )
        }
        if (emergencyStop) {
            Text("紧急停用已开启，规则全部拦截", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        if (dryRunResult != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))) {
                Text(
                    "试运行：$dryRunResult",
                    Modifier.padding(10.dp),
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        lastExecuted?.let {
            Spacer(Modifier.height(6.dp))
            Text("上次执行：$it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        }
        Spacer(Modifier.height(8.dp))

        if (rules.isEmpty() && !showNew) {
            Text(
                "尚无规则。点击下方「新建规则」，设置触发条件与动作。\n\n" +
                    "命中策略：优先级高的规则生效；同优先级后创建的规则胜出（最后写入胜出）。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 13.sp,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(rules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggle = { vm.engine.setRuleEnabled(rule.id, it) },
                        onRemove = { vm.engine.removeRule(rule.id) },
                        onDryRun = {
                            dryRunResult = vm.engine.dryRun(rule)
                            outcome = null
                        },
                        onExecute = {
                            scope.launch {
                                outcome = vm.engine.execute(rule)
                                dryRunResult = null
                            }
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (!showNew) {
            Button(onClick = { showNew = true }, modifier = Modifier.fillMaxWidth()) { Text("新建规则") }
        } else {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("新建规则", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名") }, singleLine = true)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = triggerPkg,
                        onValueChange = { triggerPkg = it },
                        label = { Text("触发应用包名（留空=任意前台，需授权使用情况访问）") },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = triggerTime,
                        onValueChange = { triggerTime = it },
                        label = { Text("定时触发（HH:mm，留空=不启用；应用存活期间生效）") },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SceneEngine.ActionType.entries.forEach { t ->
                            OutlinedButton(
                                onClick = { actionType = t },
                                modifier = Modifier.weight(1f).height(30.dp),
                            ) {
                                Text(t.label, fontSize = 10.5.sp,
                                    color = if (actionType == t) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = actionValue,
                        onValueChange = { actionValue = it },
                        label = {
                            Text(
                                when (actionType) {
                                    SceneEngine.ActionType.CPU_PRESET -> "预设：省电/均衡/性能/极致"
                                    SceneEngine.ActionType.REFRESH_RATE -> "Hz（如 120）"
                                    SceneEngine.ActionType.ANIMATION_SCALE -> "倍率（如 0.5）"
                                },
                            )
                        },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = priority.toString(),
                        onValueChange = { priority = it.toIntOrNull() ?: 0 },
                        label = { Text("优先级（越大越优先）") },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                vm.engine.addRule(
                                    name.ifBlank { "规则${System.currentTimeMillis() % 1000}" },
                                    triggerPkg,
                                    actionType,
                                    actionValue,
                                    priority,
                                    triggerTime,
                                )
                                showNew = false
                                name = ""; triggerPkg = ""; triggerTime = ""; actionValue = "性能"
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("保存") }
                        OutlinedButton(onClick = { showNew = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                ioMode = true
                                ioText = vm.engine.exportRules()
                                showIo = true
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("导出规则", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = {
                                ioMode = false
                                ioText = ""
                                showIo = true
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("导入规则", fontSize = 12.sp) }
                    }
                }
            }
        }
    }

    if (showIo) {
        AlertDialog(
            onDismissRequest = { showIo = false },
            title = { Text(if (ioMode) "导出规则" else "导入规则") },
            text = {
                Column {
                    OutlinedTextField(
                        value = ioText,
                        onValueChange = { ioText = it },
                        label = { Text(if (ioMode) "复制以下内容保存" else "粘贴规则文本（竖线分隔格式）") },
                        minLines = 6,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!ioMode) {
                        Spacer(Modifier.height(4.dp))
                        Text("格式：id|名称|启用|优先级|触发包名|定时|动作类型|动作值|版本，每行一条，非法行自动跳过。",
                            fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (!ioMode) {
                        val n = vm.engine.importRules(ioText)
                        outcome = Outcome.Success("导入 $n 条规则")
                    }
                    showIo = false
                }) { Text(if (ioMode) "完成" else "导入") }
            },
            dismissButton = {
                TextButton(onClick = { showIo = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun RuleCard(
    rule: SceneEngine.SceneRule,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onDryRun: () -> Unit,
    onExecute: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rule.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                Text("v${rule.version}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Switch(checked = rule.enabled, onCheckedChange = onToggle)
            }
            Text(
                "触发：${rule.triggerPackage ?: "任意前台应用"}${rule.triggerTime?.let { " · 定时 $it" } ?: ""} · 动作：${rule.actionType.label} ${rule.actionValue} · 优先级 ${rule.priority}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDryRun, modifier = Modifier.weight(1f).height(28.dp)) {
                    Text("试运行", fontSize = 10.5.sp)
                }
                OutlinedButton(onClick = onExecute, modifier = Modifier.weight(1f).height(28.dp)) {
                    Text("立即执行", fontSize = 10.5.sp)
                }
                TextButton(onClick = onRemove, modifier = Modifier.weight(1f)) {
                    Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                }
            }
        }
    }
}
