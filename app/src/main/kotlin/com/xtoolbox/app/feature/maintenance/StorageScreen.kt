package com.xtoolbox.app.feature.maintenance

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
import com.xtoolbox.app.core.maintenance.StorageManager
import com.xtoolbox.app.core.transaction.Outcome
import com.xtoolbox.app.ui.components.MetricTile
import com.xtoolbox.app.ui.components.ModuleScaffold
import com.xtoolbox.app.ui.components.OutcomeBanner
import kotlinx.coroutines.launch

/**
 * 存储页（§3.2 存储与清理：总览 / 缓存扫描清理（回收站可撤销）/ 大文件）。
 */
class StorageViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val manager: StorageManager = container.storageManager
    private val _overview = androidx.compose.runtime.mutableStateOf<StorageManager.StorageOverview?>(null)
    val overview = _overview
    private val _caches = androidx.compose.runtime.mutableStateOf<List<StorageManager.CacheCandidate>>(emptyList())
    val caches = _caches
    private val _large = androidx.compose.runtime.mutableStateOf<List<StorageManager.LargeFile>>(emptyList())
    val large = _large
    private val _scanning = androidx.compose.runtime.mutableStateOf(false)
    val scanning = _scanning

    fun refresh() {
        viewModelScope.launch {
            _overview.value = manager.overview()
            _scanning.value = true
            _caches.value = manager.scanCaches()
            _large.value = manager.scanLargeFiles()
            _scanning.value = false
        }
    }

    fun clearCache(pkg: String, onDone: (Outcome) -> Unit) {
        viewModelScope.launch { onDone(manager.clearCacheToTrash(pkg)) }
    }

    fun restore(pkg: String, onDone: (Outcome) -> Unit) {
        viewModelScope.launch { onDone(manager.restoreFromTrash(pkg)) }
    }

    fun moveToTrash(path: String, onDone: (Outcome) -> Unit) {
        viewModelScope.launch { onDone(manager.moveLargeFileToTrash(path)) }
    }
}

@Composable
fun StorageScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: StorageViewModel = viewModel()
    val overview by vm.overview
    val caches by vm.caches
    val large by vm.large
    val scanning by vm.scanning
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf<Outcome?>(null) }

    ModuleScaffold(title = "存储", onBack = onBack, modifier = modifier) {
        Button(onClick = vm::refresh, enabled = !scanning, modifier = Modifier.fillMaxWidth()) {
            Text(if (scanning) "扫描中…" else "扫描 / 刷新")
        }
        Spacer(Modifier.height(8.dp))
        OutcomeBanner(outcome)
        Spacer(Modifier.height(6.dp))

        overview?.let { o ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("总容量", o.totalBytes?.let { gb(it) } ?: "--", "GB", Modifier.weight(1f))
                MetricTile("已用", o.usedBytes?.let { gb(it) } ?: "--", "GB", Modifier.weight(1f))
                MetricTile("可用", o.freeBytes?.let { gb(it) } ?: "--", "GB", Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))

        Text("应用缓存（清理 = 移入回收站，可撤销；L2）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        if (caches.isEmpty()) {
            Text(
                "未扫描到用户应用缓存（需要 Root 读 /data/data；或以 ShizukuXX 授权的有限能力）。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontSize = 12.sp,
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                items(caches) { c ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(c.packageName, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(c.cacheBytes?.let { mb(it) } ?: "--", fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            }
                            OutlinedButton(
                                onClick = {
                                    vm.clearCache(c.packageName) { outcome = it }
                                    scope.launch { vm.refresh() }
                                },
                                modifier = Modifier.height(28.dp),
                            ) { Text("清理", fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = {
                                    vm.restore(c.packageName) { outcome = it }
                                    scope.launch { vm.refresh() }
                                },
                                modifier = Modifier.height(28.dp),
                            ) { Text("还原", fontSize = 11.sp) }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("大文件（≥100MB；移入回收站可撤销）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        if (large.isEmpty()) {
            Text("未扫描到大文件（需要 Root 访问 /sdcard 全量）。",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), fontSize = 12.sp)
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                items(large) { f ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.path.substringAfterLast('/'), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(mb(f.sizeBytes), fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                            }
                            OutlinedButton(
                                onClick = { vm.moveToTrash(f.path) { outcome = it } },
                                modifier = Modifier.height(28.dp),
                            ) { Text("移入回收站", fontSize = 11.sp) }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun gb(bytes: Long): String = "%.1f".format(bytes / 1024.0 / 1024.0 / 1024.0)
private fun mb(bytes: Long): String = "%.1f MB".format(bytes / 1024.0 / 1024.0)
