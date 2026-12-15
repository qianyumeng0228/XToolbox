package com.xtoolbox.app.feature.wifidebug

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.shell.SystemProbe
import com.xtoolbox.app.ui.components.PermissionBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 无线调试向导：三步引导 + 实时状态检测。
 * - 检测 5555 端口监听（/proc/net/tcp，普通模式即可）
 * - 有 Shizuku 时读取 adb_wifi_enabled 开关值
 * - 显示本机 IP，供电脑端 adb connect 使用
 */
class WifiDebugViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication<Application>() as XToolboxApp).container

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening

    private val _switchOn = MutableStateFlow<Boolean?>(null)
    val switchOn: StateFlow<Boolean?> = _switchOn

    private val _ip = MutableStateFlow<String?>(null)
    val ip: StateFlow<String?> = _ip

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    fun refresh() {
        viewModelScope.launch {
            _checking.value = true
            _listening.value = withContext(Dispatchers.IO) { SystemProbe.isAdbWirelessListening() }
            _switchOn.value = withContext(Dispatchers.IO) { SystemProbe.adbWifiEnabled() }
            _ip.value = withContext(Dispatchers.IO) { SystemProbe.localIpAddress() }
            _checking.value = false
        }
    }
}

@Composable
fun WifiDebugScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val viewModel: WifiDebugViewModel = viewModel()
    val listening by viewModel.listening.collectAsState()
    val switchOn by viewModel.switchOn.collectAsState()
    val ip by viewModel.ip.collectAsState()
    val checking by viewModel.checking.collectAsState()

    LaunchedEffect(Unit) { viewModel.refresh() }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "返回") }
            Text("无线调试向导", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { viewModel.refresh() }, enabled = !checking) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 状态卡
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (listening) Color(0xFF123B1E) else MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .background(if (listening) Color(0xFF3DDC7A) else Color(0xFF8A8F98), CircleShape),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (listening) "无线调试：已监听 5555 端口" else "无线调试：未开启",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                        if (ip != null) {
                            Text(
                                "电脑端连接：adb connect ${ip}:5555",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                            )
                        }
                    }
                    if (checking) Text("检测中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
            }

            if (switchOn != null) {
                Text(
                    "系统开关（adb_wifi_enabled）= ${if (switchOn == true) "开" else "关"}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }

            Button(
                onClick = {
                    try {
                        context.startActivity(
                            Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } catch (_: Throwable) {
                        // Android 10 及以下没有无线调试设置页，退回开发者选项
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("打开无线调试设置") }

            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/qianyumeng0228/ShizukuX"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("查看 ShizukuX 配对教程") }

            Text("操作步骤", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            StepCard(1, "开启开发者选项", "设置 → 关于手机 → 连点「版本号」7 次", done = true)
            StepCard(
                2,
                "打开「开发者选项」内的无线调试",
                "首次开启会要求「使用配对码配对设备」：在无线调试页点「使用配对码配对设备」，记下 IP 与 6 位配对码",
                done = listening,
            )
            StepCard(
                3,
                "电脑端配对并连接",
                "电脑上执行 adb pair <ip>:<配对端口>（输入配对码），随后 adb connect <ip>:5555",
                done = listening,
            )
            StepCard(
                4,
                "返回本应用授权 ShizukuX",
                "连接成功后回到 X 工具箱「我的」页点击「ShizukuX 授权」，选择 ShizukuX 服务后完成",
                done = false,
            )

            Spacer(Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("能力边界", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.width(8.dp))
                        PermissionBadge(PrivilegeLevel.NORMAL)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "无线调试端口检测无需任何权限；adb_wifi_enabled 开关值需 ShizukuX（shell 权限）。\n" +
                            "Wireless Debugging 是 Android 11+ 功能，本机 API ${android.os.Build.VERSION.SDK_INT}。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StepCard(step: Int, title: String, desc: String, done: Boolean) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(
                        if (done) Color(0xFF3DDC7A) else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$step",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (done) Color(0xFF063A18) else MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                Spacer(Modifier.height(3.dp))
                Text(desc, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
            }
        }
    }
}
