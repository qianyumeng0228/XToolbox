package com.xtoolbox.app.feature.logcat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.core.shell.LogcatClient
import com.xtoolbox.app.ui.theme.CapPartial
import com.xtoolbox.app.ui.theme.CapSupported

/**
 * 日志 / 崩溃 / ANR 页（P0-2）。
 * 实时 logcat 流 + 崩溃/ANR 历史快照；需 ShizukuX，未授权时展示原因与升级引导。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogcatScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LogcatViewModel = viewModel(),
) {
    val running by viewModel.running.collectAsState()
    val lines by viewModel.lines.collectAsState()
    val buffer by viewModel.buffer.collectAsState()
    val minLevel by viewModel.minLevel.collectAsState()
    val keyword by viewModel.keyword.collectAsState()
    val history by viewModel.history.collectAsState()
    val historyBusy by viewModel.historyBusy.collectAsState()
    val canRead = viewModel.canRead()

    var tab by remember { mutableStateOf(0) }
    val clipboard = LocalClipboardManager.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("日志与崩溃") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (tab == 0) {
                        IconButton(onClick = viewModel::clear, enabled = lines.isNotEmpty()) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "清空")
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(lines.joinToString("\n") { it.raw }))
                            },
                            enabled = lines.isNotEmpty(),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "复制全部")
                        }
                        IconButton(onClick = viewModel::share, enabled = lines.isNotEmpty()) {
                            Icon(Icons.Filled.Share, contentDescription = "导出")
                        }
                    } else {
                        IconButton(onClick = viewModel::refreshHistory, enabled = !historyBusy) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(Modifier.padding(innerPadding).fillMaxSize()) {
            if (!canRead) {
                NoShizukuBanner()
            }
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("实时") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("崩溃") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("ANR") })
            }
            when (tab) {
                0 -> LiveLogTab(
                    running = running,
                    lines = lines,
                    buffer = buffer,
                    minLevel = minLevel,
                    keyword = keyword,
                    canRead = canRead,
                    onBuffer = viewModel::setBuffer,
                    onLevel = viewModel::setMinLevel,
                    onKeyword = viewModel::setKeyword,
                    onStart = viewModel::start,
                    onStop = viewModel::stop,
                )
                1 -> CrashTab(history.crashes, historyBusy, viewModel::refreshHistory)
                else -> AnrTab(history.anrs, historyBusy, viewModel::refreshHistory)
            }
        }
    }
}

@Composable
private fun NoShizukuBanner() {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "读取系统日志需要 ShizukuX（shell 身份）。请在 ShizukuX 应用启动并授权本应用后再试。",
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontSize = 12.5.sp,
            )
        }
    }
}

@Composable
private fun LiveLogTab(
    running: Boolean,
    lines: List<LogcatClient.LogLine>,
    buffer: String,
    minLevel: Char,
    keyword: String,
    canRead: Boolean,
    onBuffer: (String) -> Unit,
    onLevel: (Char) -> Unit,
    onKeyword: (String) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val listState = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        // 过滤区
        Column(Modifier.padding(horizontal = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                listOf("main", "system", "crash").forEach { b ->
                    FilterChip(
                        selected = buffer == b,
                        onClick = { onBuffer(b) },
                        label = { Text(b, fontSize = 12.sp) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                listOf('V', 'D', 'I', 'W', 'E', 'F').forEach { l ->
                    FilterChip(
                        selected = minLevel == l,
                        onClick = { onLevel(l) },
                        label = { Text(l.toString(), fontSize = 12.sp) },
                    )
                }
            }
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeyword,
                label = { Text("关键字过滤") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (running) "采集中 · ${lines.size} 行" else if (lines.isEmpty()) "未开始" else "已停止 · ${lines.size} 行",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                if (!running) {
                    TextButton(onClick = onStart, enabled = canRead) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("开始")
                    }
                } else {
                    TextButton(onClick = onStop) {
                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("停止")
                    }
                }
            }
        }

        // 日志区
        if (lines.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (running) "等待日志…" else "点击「开始」采集实时日志",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(lines) { line ->
                    LogLineRow(line)
                }
            }
        }
    }
}

@Composable
private fun LogLineRow(line: LogcatClient.LogLine) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            line.levelLabel,
            color = levelColor(line.level),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(16.dp),
        )
        Text(
            buildString {
                append(line.time ?: "")
                append(' ')
                append(line.tag ?: "")
                append(' ')
                append(line.message)
            },
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
        )
    }
}

private fun levelColor(level: Char?): Color = when (level) {
    'V' -> Color(0xFF90A4AE)
    'D' -> Color(0xFF4F8CFF)
    'I' -> CapSupported
    'W' -> CapPartial
    'E', 'F' -> Color(0xFFEF4444)
    else -> Color(0xFF90A4AE)
}

@Composable
private fun CrashTab(
    crashes: List<LogcatClient.CrashEntry>,
    busy: Boolean,
    onRefresh: () -> Unit,
) {
    if (crashes.isEmpty()) {
        EmptyHint(busy, "无崩溃记录（crash 缓冲区为空）", onRefresh)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(crashes) { crash ->
            var expanded by remember { mutableStateOf(false) }
            Card(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(crash.time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        crash.summary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEF4444),
                    )
                    if (expanded) {
                        Spacer(Modifier.height(6.dp))
                        crash.stackLines.forEach { s ->
                            Text(
                                s,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnrTab(
    anrs: List<LogcatClient.AnrEntry>,
    busy: Boolean,
    onRefresh: () -> Unit,
) {
    if (anrs.isEmpty()) {
        EmptyHint(busy, "无 ANR 记录（dropbox 中无 ANR 条目）", onRefresh)
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(anrs) { anr ->
            var expanded by remember { mutableStateOf(false) }
            Card(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(anr.time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    Spacer(Modifier.height(2.dp))
                    Text(anr.summary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = CapPartial)
                    if (expanded) {
                        Spacer(Modifier.height(6.dp))
                        anr.detailLines.forEach { s ->
                            Text(
                                s,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHint(busy: Boolean, text: String, onRefresh: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onRefresh, enabled = !busy) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("刷新")
            }
        }
    }
}
