package com.xtoolbox.app.feature.apps

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import com.xtoolbox.app.core.shell.AppFreezeManager
import com.xtoolbox.app.ui.components.PermissionBadge
import com.xtoolbox.app.ui.components.UpgradeGuideDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

data class AppItem(
    val label: String,
    val packageName: String,
    val versionName: String,
    val isSystem: Boolean,
    val enabled: Boolean,
    val icon: Drawable?,
    val freezeState: AppFreezeManager.AppFreezeState = AppFreezeManager.AppFreezeState.ACTIVE,
)

/**
 * 第一个纵向切片：应用管理。
 * 普通模式可浏览；冻结/解冻需 Shizuku —— 点击冻结时由 Router 判定，
 * 权限不足弹升级引导，权限足够直接执行 pm 命令（架构闭环演示）。
 */
class AppListViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication<Application>() as XToolboxApp).container
    private val pm = app.packageManager
    val freezeManager: AppFreezeManager = container.freezeManager

    private val _apps = androidx.compose.runtime.mutableStateOf<List<AppItem>>(emptyList())
    val apps = _apps

    private val _query = androidx.compose.runtime.mutableStateOf("")
    val query = _query

    /** 最近一次批量停用探测结果（三态判定用；探测失败为空集） */
    private var suspendedSet: Set<String> = emptySet()

    init {
        load()
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    fun load() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = freezeManager.suspendedPackages()
            if (s.isNotEmpty() || s.isEmpty()) suspendedSet = s
            val all = queryInstalledViaShell() ?: queryInstalledApps()
            withContext(Dispatchers.Main) { _apps.value = all }
        }
    }

    /** 单包实时三态（供详情弹窗展示，动态探测 bucket） */
    suspend fun resolveLiveState(packageName: String, enabled: Boolean): AppFreezeManager.AppFreezeState {
        val bucket = freezeManager.standbyBucket(packageName)
        return freezeManager.resolveState(enabled, suspendedSet, packageName, bucket)
    }

    /**
     * 全量应用列表（优先）：
     * MIUI 上 getInstalledApplications/getInstalledPackages 枚举受包可见性限制只返回 1 个包
     * （即使已声明 QUERY_ALL_PACKAGES），但按包名 getApplicationInfo 查询不受限。
     * 因此经 Shizuku shell `pm list packages` 拿全量包名，再逐包查详情。
     * 权限不足返回 null（调用方回退普通枚举）。
     */
    private suspend fun queryInstalledViaShell(): List<AppItem>? {
        val res = container.router.execute(
            ShellCommand("pm list packages --user 0"),
            PrivilegeLevel.SHIZUKU,
        )
        if (res.exitCode == ShellResult.EXIT_INSUFFICIENT) return null
        if (!res.isSuccess) return emptyList()
        val pkgs = Regex("package:(\\S+)").findAll(res.stdout)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
        val collator = Collator.getInstance(Locale.CHINA)
        return pkgs.mapNotNull { pkg ->
            runCatching {
                val ai = pm.getApplicationInfo(pkg, 0)
                toItem(ai)
            }.getOrNull()
        }.sortedWith(compareBy(collator) { it.label })
    }

    private fun queryInstalledApps(): List<AppItem> {
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_META_DATA
        val infos = if (android.os.Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(flags)
        }
        val collator = Collator.getInstance(Locale.CHINA)
        return infos
            .mapNotNull { ai -> toItem(ai) }
            .sortedWith(compareBy(collator) { it.label })
    }

    private fun toItem(ai: ApplicationInfo): AppItem? {
        val label = try {
            ai.loadLabel(pm).toString()
        } catch (_: Throwable) {
            return null
        }
        val version = try {
            pm.getPackageInfo(ai.packageName, 0).versionName ?: ""
        } catch (_: Throwable) {
            ""
        }
        val icon = try {
            ai.loadIcon(pm)
        } catch (_: Throwable) {
            null
        }
        return AppItem(
            label = label,
            packageName = ai.packageName,
            versionName = version,
            isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            enabled = ai.enabled,
            icon = icon,
            freezeState = freezeManager.resolveState(ai.enabled, suspendedSet, ai.packageName),
        )
    }

    fun filtered(): List<AppItem> {
        val q = _query.value.trim().lowercase()
        if (q.isEmpty()) return _apps.value
        return _apps.value.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }
}

@Composable
fun AppListScreen(onBack: () -> Unit, onOpenAppOps: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val viewModel: AppListViewModel = viewModel()
    val apps by viewModel.apps
    val query by viewModel.query
    val scope = rememberCoroutineScope()
    var showUpgrade by remember { mutableStateOf(false) }
    // 三态操作弹窗目标（防误触：冻结类操作不可逆性较高，先选态、先确认）
    var pendingAction by remember { mutableStateOf<AppItem?>(null) }
    // 弹窗内实时状态（动态探测 bucket 后展示）
    var liveState by remember { mutableStateOf<AppFreezeManager.AppFreezeState?>(null) }

    suspend fun executeFreezeAction(
        app: AppItem,
        action: suspend (AppFreezeManager) -> ShellResult,
        successMsg: String,
        failMsg: String,
    ) {
        val res = action(viewModel.freezeManager)
        if (res.isSuccess) {
            Toast.makeText(context, successMsg, Toast.LENGTH_SHORT).show()
            viewModel.load()
        } else if (res.exitCode == ShellResult.EXIT_INSUFFICIENT) {
            showUpgrade = true
        } else {
            Toast.makeText(context, "$failMsg：${res.error ?: "未知错误"}", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 顶栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Text("应用管理", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenAppOps) {
                Icon(Icons.Filled.Tune, null, Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("AppOps")
            }
            PermissionBadge(PrivilegeLevel.SHIZUKU)
        }

        // 搜索
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text("搜索应用 / 包名") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
        )

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(viewModel.filtered(), key = { it.packageName }) { app ->
                AppRow(
                    app = app,
                    isSelf = app.packageName == context.packageName,
                    onManage = {
                        // 禁止冻结自身：冻结后本应用将无法运行、图标消失，且需 Shizuku 才能解冻
                        if (app.packageName == context.packageName) {
                            Toast.makeText(context, "不能冻结本应用", Toast.LENGTH_SHORT).show()
                        } else {
                            pendingAction = app
                            liveState = null
                            scope.launch {
                                liveState = viewModel.resolveLiveState(app.packageName, app.enabled)
                            }
                        }
                    },
                )
            }
        }
    }

    // 三态操作弹窗
    pendingAction?.let { app ->
        FreezeActionDialog(
            app = app,
            state = liveState ?: app.freezeState,
            onDismiss = { pendingAction = null },
            onFreeze = {
                val target = app
                pendingAction = null
                scope.launch {
                    executeFreezeAction(
                        target,
                        action = { it.freeze(target.packageName) },
                        successMsg = "已冻结：${target.label}",
                        failMsg = "冻结失败",
                    )
                }
            },
            onSuspend = {
                val target = app
                pendingAction = null
                scope.launch {
                    executeFreezeAction(
                        target,
                        action = { it.suspend(target.packageName) },
                        successMsg = "已停用：${target.label}",
                        failMsg = "停用失败",
                    )
                }
            },
            onHibernate = {
                val target = app
                pendingAction = null
                scope.launch {
                    executeFreezeAction(
                        target,
                        action = { it.hibernate(target.packageName) },
                        successMsg = "已休眠：${target.label}",
                        failMsg = "休眠失败",
                    )
                }
            },
            onRestore = {
                val target = app
                pendingAction = null
                scope.launch {
                    executeFreezeAction(
                        target,
                        action = {
                            when (liveState ?: target.freezeState) {
                                AppFreezeManager.AppFreezeState.FROZEN -> it.unfreeze(target.packageName)
                                AppFreezeManager.AppFreezeState.SUSPENDED -> it.unsuspend(target.packageName)
                                else -> it.unHibernate(target.packageName)
                            }
                        },
                        successMsg = "已恢复：${target.label}",
                        failMsg = "恢复失败",
                    )
                }
            },
        )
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
private fun rememberAppIcon(drawable: Drawable?): Painter? {
    // Compose 1.6+ 移除了 rememberDrawablePainter，改为 BitmapPainter + toBitmap 等价实现
    val bitmap = remember(drawable) {
        drawable?.toBitmap()?.asImageBitmap()
    }
    return bitmap?.let { BitmapPainter(it) }
}

@Composable
private fun AppRow(app: AppItem, isSelf: Boolean, onManage: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon: Painter? = rememberAppIcon(app.icon)
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                if (icon != null) {
                    androidx.compose.foundation.Image(
                        painter = icon,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    app.label,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${app.packageName} · v${app.versionName}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.size(8.dp))
            if (app.isSystem) {
                Text("系统", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(8.dp))
            }
            // 状态标记 + 管理入口
            if (app.freezeState != AppFreezeManager.AppFreezeState.ACTIVE) {
                Text(
                    app.freezeState.label,
                    fontSize = 10.5.sp,
                    color = when (app.freezeState) {
                        AppFreezeManager.AppFreezeState.FROZEN -> MaterialTheme.colorScheme.error
                        AppFreezeManager.AppFreezeState.SUSPENDED -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.size(8.dp))
            }
            if (isSelf) {
                // 自身不可冻结：置灰并禁用
                IconButton(onClick = {}, enabled = false) {
                    Icon(
                        Icons.Filled.AcUnit,
                        contentDescription = "不能冻结本应用",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                    )
                }
            } else {
                IconButton(onClick = onManage) {
                    Icon(
                        if (app.freezeState == AppFreezeManager.AppFreezeState.ACTIVE) {
                            Icons.Filled.AcUnit
                        } else {
                            Icons.Filled.LockOpen
                        },
                        contentDescription = "管理 ${app.label}",
                        tint = if (app.freezeState == AppFreezeManager.AppFreezeState.ACTIVE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    )
                }
            }
        }
    }
}

/** 三态操作弹窗：冻结（重）/ 停用（中）/ 休眠（轻），非正常态提供恢复 */
@Composable
private fun FreezeActionDialog(
    app: AppItem,
    state: AppFreezeManager.AppFreezeState,
    onDismiss: () -> Unit,
    onFreeze: () -> Unit,
    onSuspend: () -> Unit,
    onHibernate: () -> Unit,
    onRestore: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("三态管理 · ${app.label}") },
        text = {
            Column {
                Text("当前状态：${state.label}（${state.desc}）", fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                if (state == AppFreezeManager.AppFreezeState.ACTIVE) {
                    ActionOption(
                        label = "冻结",
                        desc = "完全禁用，无法运行；解冻需通过本应用",
                        danger = true,
                        onClick = onFreeze,
                    )
                    Spacer(Modifier.height(8.dp))
                    ActionOption(
                        label = "停用",
                        desc = "图标置灰，点击提示已停用；恢复快捷",
                        danger = false,
                        onClick = onSuspend,
                    )
                    Spacer(Modifier.height(8.dp))
                    ActionOption(
                        label = "休眠",
                        desc = "限制后台活动，可正常使用；最轻量",
                        danger = false,
                        onClick = onHibernate,
                    )
                } else {
                    ActionOption(
                        label = "恢复",
                        desc = "恢复为正常状态",
                        danger = false,
                        onClick = onRestore,
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun ActionOption(
    label: String,
    desc: String,
    danger: Boolean,
    onClick: () -> Unit,
) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            if (danger) Icons.Filled.Report else Icons.Filled.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.size(6.dp))
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.Start) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
    }
}
