package com.xtoolbox.app.feature.profile

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.xtoolbox.app.ui.components.PlayListRow
import com.xtoolbox.app.ui.components.SectionHeader
import com.xtoolbox.app.ui.theme.BrandBlue
import com.xtoolbox.app.ui.theme.LevelDeviceOwner
import com.xtoolbox.app.ui.theme.LevelRoot
import com.xtoolbox.app.ui.theme.LevelShizuku
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ProfileViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication<Application>() as XToolboxApp).container

    private val _status = MutableStateFlow(PrivilegeStatus.unknown())
    val status: StateFlow<PrivilegeStatus> = _status

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _busy.value = true
            container.router.invalidateCache()
            _status.value = container.privilegeStatus()
            _busy.value = false
        }
    }

    /** ShizukuX 进程 UID（仅展示） */
    fun shizukuUid(): Int = try {
        rikka.shizuku.Shizuku.getUid()
    } catch (_: Throwable) {
        -1
    }

    /** 服务端是否为 ShizukuX（增强 API 事务应答） */
    fun shizukuXServerVerified(): Boolean =
        runCatching { container.shizukuXAuth.isShizukuXServer() }.getOrDefault(false)

    /** ShizukuX 增强 API（Plus 服务）是否可用 */
    fun shizukuXPlusEnabled(): Boolean =
        runCatching { rikka.shizuku.ShizukuXAPI.isEnhancedApiSupported() }.getOrDefault(false)

    /** ShizukuX 内置设备所有者借权是否可用（仅接受 ShizukuX 服务端） */
    fun shizukuXDhizukuAvailable(): Boolean =
        runCatching { container.shizukuXAuth.deviceOwnerAvailable() }.getOrDefault(false)

    /** 发起 ShizukuX 授权申请（需 Activity 上下文），授权完成后自动刷新状态 */
    fun requestShizukuPermission(activity: Activity) {
        container.shizukuClient.requestPermission(REQUEST_CODE_SHIZUKU) { granted ->
            if (granted) refresh()
        }
    }

    companion object {
        private const val REQUEST_CODE_SHIZUKU = 0x7887
    }
}

/** 列表条目（爱玩机用户页分区列表） */
private data class RowItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val action: RowAction,
)

private enum class RowAction {
    TOAST, PERMISSION_DIALOG, ABOUT_DIALOG, REQUEST_SHIZUKU, WIFI_DEBUG,
}

/**
 * 「用户」页（复刻爱玩机工具箱用户页布局与名称）：
 * 蓝色横幅 + 点击登录卡 + 帮助与解惑 / 我的捐赠 / 服务中心 / 云-服务中心 / 精神赞助。
 */
@Composable
fun ProfileScreen(
    onOpenWifiDebug: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = viewModel(),
) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsState()
    var showPermission by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    val groups: List<Pair<String, List<RowItem>>> = listOf(
        "帮助与解惑" to listOf(
            RowItem("应用官网", "入门快人一步，解决99%问题，不看吃亏！", Icons.Filled.Home, RowAction.TOAST),
        ),
        "我的捐赠" to listOf(
            RowItem("捐赠/支付渠道", "支持开发者", Icons.Filled.Payments, RowAction.TOAST),
            RowItem("我的资产", "捐赠记录", Icons.Filled.CardGiftcard, RowAction.TOAST),
            RowItem("捐赠排行", "感恩榜", Icons.Filled.WorkspacePremium, RowAction.TOAST),
        ),
        "服务中心" to listOf(
            RowItem("应用设置", "偏好与行为", Icons.Filled.Settings, RowAction.TOAST),
            RowItem("权限中心", "ShizukuX / DO / Root 状态", Icons.Filled.Security, RowAction.PERMISSION_DIALOG),
            RowItem("主题管理", "外观与主题", Icons.Filled.Palette, RowAction.TOAST),
            RowItem("关于应用", "版本与包名", Icons.Filled.Info, RowAction.ABOUT_DIALOG),
        ),
        "云-服务中心" to listOf(
            RowItem("云便签", "跨设备笔记", Icons.Filled.Cloud, RowAction.TOAST),
            RowItem("服务器检测", "服务可用性", Icons.Filled.HeadsetMic, RowAction.TOAST),
            RowItem("内测群认证", "加入内测", Icons.Filled.Groups, RowAction.TOAST),
            RowItem("交流/反馈", "问题反馈", Icons.Filled.Email, RowAction.TOAST),
        ),
        "精神赞助" to listOf(
            RowItem("支付宝红包", "小额支持", Icons.Filled.Favorite, RowAction.TOAST),
            RowItem("推广与分享", "推荐给朋友", Icons.Filled.Share, RowAction.TOAST),
            RowItem("五星好评", "应用市场评分", Icons.Filled.ThumbUp, RowAction.TOAST),
            RowItem("参与教程", "编写教程", Icons.Filled.Build, RowAction.TOAST),
        ),
    )

    fun handle(item: RowItem) {
        when (item.action) {
            RowAction.TOAST -> toast("${item.title}：功能接入中，可自行绑定")
            RowAction.PERMISSION_DIALOG -> showPermission = true
            RowAction.ABOUT_DIALOG -> showAbout = true
            RowAction.REQUEST_SHIZUKU -> {
                val activity = context as? Activity
                if (activity != null) viewModel.requestShizukuPermission(activity) else toast("需要 Activity 上下文")
            }
            RowAction.WIFI_DEBUG -> onOpenWifiDebug()
        }
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item {
            BlueHeader(
                title = "X工具箱",
                subtitle = "用户",
                trailing = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "检测", tint = Color.White)
                    }
                },
            )
        }

        // 点击登录卡
        item {
            Card(
                onClick = {
                    if (!status.shizukuReady) {
                        val activity = context as? Activity
                        if (activity != null) viewModel.requestShizukuPermission(activity)
                    } else {
                        toast("已授权 · ShizukuX 状态就绪")
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                colors = CardDefaults.cardColors(containerColor = BrandBlue),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).background(Color.White.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (status.shizukuReady) Icons.Filled.AdminPanelSettings else Icons.Filled.Person,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (status.shizukuReady) "已登录 · ${status.max.label}" else "点击登录",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            if (status.shizukuReady) "权限就绪，可访问全部功能" else "登录后体验最佳",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }

        // 分区列表
        groups.forEach { (title, items) ->
            item {
                SectionHeader(title, modifier = Modifier.padding(horizontal = 16.dp))
            }
            items.chunked(2).forEach { row ->
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { item ->
                            PlayListRow(
                                title = item.title,
                                subtitle = item.subtitle,
                                icon = item.icon,
                                onClick = { handle(item) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showPermission) {
        AlertDialog(
            onDismissRequest = { showPermission = false },
            title = { Text("权限中心") },
            text = {
                Column {
                    StatusLine("ShizukuX 服务端", viewModel.shizukuXServerVerified(), LevelShizuku, detail = "UID ${viewModel.shizukuUid()}")
                    StatusLine("ShizukuX 授权", status.shizukuReady, LevelShizuku)
                    StatusLine("ShizukuX 增强 API", viewModel.shizukuXPlusEnabled(), LevelShizuku)
                    StatusLine("ShizukuX DO 借权", viewModel.shizukuXDhizukuAvailable(), LevelDeviceOwner)
                    StatusLine("设备所有者 (DO)", status.doActive, LevelDeviceOwner)
                    StatusLine("Root", status.rootReady, LevelRoot)
                    if (!status.shizukuReady) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = {
                            val activity = context as? Activity
                            if (activity != null) viewModel.requestShizukuPermission(activity)
                        }) { Text("申请 ShizukuX 授权") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPermission = false }) { Text("关闭") }
            },
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("关于应用") },
            text = {
                Column {
                    Text("X 工具箱 v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("包名：${context.packageName}", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "界面复刻爱玩机工具箱布局与名称，功能以 ShizukuX / 免 Root 优先的系统性能与治理能力实现。",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun StatusLine(
    label: String,
    ok: Boolean,
    color: Color,
    detail: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
        if (detail != null) {
            Text(detail, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            Spacer(Modifier.size(8.dp))
        }
        Text(
            if (ok) "已就绪" else "未就绪",
            color = if (ok) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
