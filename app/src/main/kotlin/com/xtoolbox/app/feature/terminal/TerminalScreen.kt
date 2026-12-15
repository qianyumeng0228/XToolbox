package com.xtoolbox.app.feature.terminal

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.shell.TerminalSession
import com.xtoolbox.app.ui.components.PermissionBadge
import com.xtoolbox.app.ui.components.UpgradeGuideDialog
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shell 终端（rish 等价）：基于 Shizuku 持久会话的交互式终端。
 * 普通模式进入时提示升级；会话生命周期随 ViewModel 清理。
 */
class TerminalViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication<Application>() as XToolboxApp).container

    private val _session = MutableStateFlow<TerminalSession?>(null)
    val session: StateFlow<TerminalSession?> = _session

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    /** 打开会话；返回 false 表示权限不足或创建失败 */
    fun open() {
        if (_session.value != null) return
        viewModelScope.launch {
            _busy.value = true
            val process = withContext(Dispatchers.IO) {
                container.shizukuClient.openShell()
            }
            if (process != null) {
                val s = TerminalSession(process)
                _session.value = s
                _ready.value = true
            } else {
                _ready.value = false
            }
            _busy.value = false
        }
    }

    fun send(command: String) {
        _session.value?.send(command)
    }

    override fun onCleared() {
        _session.value?.close()
        _session.value = null
        super.onCleared()
    }
}

@Composable
fun TerminalScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val viewModel: TerminalViewModel = viewModel()
    val session by viewModel.session.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val ready by viewModel.ready.collectAsState()
    val output by (session?.output ?: remember { MutableStateFlow("") }).collectAsState()
    var input by remember { mutableStateOf("") }
    var showUpgrade by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (session == null) viewModel.open()
    }
    LaunchedEffect(output) {
        if (listState.layoutInfo.totalItemsCount > 0) {
            listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "返回") }
            Text("终端", style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            PermissionBadge(PrivilegeLevel.SHIZUKU)
        }

        if (session != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .background(Color(0xFF0B1220), RoundedCornerShape(12.dp)),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                ) {
                    items(if (output.isEmpty()) listOf("") else output.split('\n').toList()) { line ->
                        Text(
                            line.ifEmpty { " " },
                            color = Color(0xFF9FE8A0),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .weight(1f)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                (event.key == Key.Enter || event.key == Key.NumPadEnter)
                            ) {
                                val cmd = input.trim()
                                if (cmd.isNotEmpty()) {
                                    viewModel.send(cmd)
                                    input = ""
                                }
                                true
                            } else {
                                false
                            }
                        },
                    placeholder = { Text("输入命令，如 pm list packages") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            val cmd = input.trim()
                            if (cmd.isNotEmpty()) {
                                viewModel.send(cmd)
                                input = ""
                            }
                        },
                    ),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val cmd = input.trim()
                        if (cmd.isNotEmpty()) {
                            viewModel.send(cmd)
                            input = ""
                        }
                    },
                    enabled = ready && !busy,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "执行", tint = MaterialTheme.colorScheme.primary)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("需要 ShizukuX 权限才能打开终端会话", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "终端 = 以 shell 身份（UID 2000）运行的交互式 sh 会话，\n可执行 pm / am / settings / appops 等系统命令。",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { viewModel.open() }, enabled = !busy) {
                    Text(if (busy) "连接中…" else "重新检测")
                }
                TextButton(onClick = { showUpgrade = true }) { Text("查看授权步骤") }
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
