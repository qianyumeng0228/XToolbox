package com.xtoolbox.app.feature.home

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.BuildConfig
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.privilege.PrivilegeStatus
import com.xtoolbox.app.ui.components.BlueHeader
import com.xtoolbox.app.ui.components.PlayTile
import com.xtoolbox.app.ui.components.SectionHeader
import com.xtoolbox.app.ui.theme.BrandBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 主页（复刻爱玩机工具箱主页布局与名称）。
 * 内部存储 / GPU / 处理器 / 设备详情已移入监控页（MonitorScreen），
 * 电池温度卡片也已移入监控页，此处仅保留版本 / 更新日志 / 应用管理统计 / 快捷功能。
 */
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container

    private val _status = MutableStateFlow(PrivilegeStatus.unknown())
    val status: StateFlow<PrivilegeStatus> = _status

    private val _appStats = MutableStateFlow<Triple<Int, Int, Double?>?>(null) // all,user,sizeGb
    val appStats: StateFlow<Triple<Int, Int, Double?>?> = _appStats

    private val _updateLog = MutableStateFlow<List<String>>(emptyList())
    val updateLog: StateFlow<List<String>> = _updateLog

    init {
        refreshStatic()
    }

    private fun refreshStatic() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.router.invalidateCache()
                _status.value = container.privilegeStatus()

                val pm = getApplication<Application>().packageManager
                val apps = pm.getInstalledApplications(0)
                val userApps = apps.count { (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
                var sizeBytes = 0L
                apps.forEach { ai ->
                    runCatching { sizeBytes += File(ai.publicSourceDir).length() }
                }
                _appStats.value = Triple(apps.size, userApps, sizeBytes / 1024.0 / 1024.0 / 1024.0)

                _updateLog.value = listOf(
                    "适配 ShizukuX 免 Root 权限体系，能力审计 13 项",
                    "新增 11 个核心模块：系统微调 / 高级重启 / ART编译 / 应用治理 / GPU / IO / 温控 / 存储清理 / 联网控制 / Root生态 / 设备资产",
                    "性能监控：本应用 FPS / P95 / Janky + 全局帧率 + 温度曲线 + 悬浮窗",
                    "界面复刻爱玩机工具箱：分区双列功能卡 + 仪表盘主页 + 分区列表用户页",
                )
            }
        }
    }

    fun refreshNow() {
        refreshStatic()
    }
}

@Composable
fun HomeScreen(
    onOpenTools: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenCapability: () -> Unit,
    onOpenMonitor: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(),
) {
    val appStats by viewModel.appStats.collectAsState()
    val updateLog by viewModel.updateLog.collectAsState()

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item {
            BlueHeader(
                title = "X工具箱",
                subtitle = "主页",
                trailing = {
                    IconButton(onClick = viewModel::refreshNow) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = Color.White)
                    }
                },
            )
        }

        // 版本卡
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("S-${BuildConfig.VERSION_NAME}(试用版)", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = BrandBlue)
                        Text(
                            "X工具箱 · 免 Root 优先的系统治理中枢",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        )
                    }
                    Text(
                        "使用情况：--次数[累计]",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    )
                }
            }
        }

        // 更新日志
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text("最新版本更新日志：", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    updateLog.forEach { line ->
                        Text("• $line", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                    }
                }
            }
        }

        // 应用管理统计
        item {
            SectionHeader("应用管理", modifier = Modifier.padding(horizontal = 16.dp))
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                val stats = appStats
                Row(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
                    HomeKv("所有应用", stats?.first?.toString() ?: "--", Modifier.weight(1f))
                    HomeKv("用户应用", stats?.second?.toString() ?: "--", Modifier.weight(1f))
                    HomeKv("空间占用", stats?.third?.let { "%.2f GB".format(it) } ?: "--", Modifier.weight(1f))
                    HomeKv("流量使用", "--", Modifier.weight(1f))
                }
            }
        }

        // 快捷入口
        item {
            SectionHeader("快捷功能", modifier = Modifier.padding(horizontal = 16.dp))
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayTile("应用管理", "列表 / 冻结 / 权限", Icons.Filled.Apps, onClick = onOpenApps, modifier = Modifier.weight(1f))
                PlayTile("全部工具", "分区功能入口", Icons.Filled.Build, onClick = onOpenTools, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayTile("监控辅助", "FPS / 温度 / CPU", Icons.Filled.BarChart, onClick = onOpenMonitor, modifier = Modifier.weight(1f))
                PlayTile("能力审计", "免Root能力探测", Icons.AutoMirrored.Filled.FactCheck, onClick = onOpenCapability, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(28.dp).background(BrandBlue.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.size(10.dp))
                Text(
                    "ShizukuX 优先 · 免 Root 的系统性能与治理中枢",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/** 键值小格（上 label 下 value） */
@Composable
private fun HomeKv(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
