package com.xtoolbox.app.feature.overlay

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtoolbox.app.core.overlay.OverlayService
import com.xtoolbox.app.ui.components.ModuleScaffold

/**
 * 悬浮窗页（§5.4 悬浮窗规范）。
 * 采样三档 250/500/1000ms；启动前校验「悬浮窗权限 + 通知权限」并引导授权；
 * 前台服务 + 常驻通知；屏幕关闭自动暂停采样。
 */
class OverlayViewModel(app: Application) : AndroidViewModel(app) {
    fun hasOverlayPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)

    fun requestOverlay(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            )
        }
    }

    fun start(sampleMs: Long) {
        val app = getApplication<Application>()
        OverlayService.start(app, sampleMs)
    }

    fun stop() {
        OverlayService.stop(getApplication())
    }
}

@Composable
fun OverlayScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: OverlayViewModel = viewModel()
    val context = LocalContext.current
    var sampleMs by remember { mutableStateOf(500L) }
    var running by remember { mutableStateOf(false) }

    ModuleScaffold(title = "悬浮窗", onBack = onBack, modifier = modifier) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(12.dp)) {
                Text("全局悬浮窗（§5.4）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "前台服务 + 常驻通知，显示 FPS / 温度 / 内存占用 / CPU 频率。\n" +
                        "拖动可移动；单击折叠为小圆点；屏幕关闭自动暂停采样。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("采样间隔", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(250L, 500L, 1000L).forEach { ms ->
                FilterChip(
                    selected = sampleMs == ms,
                    onClick = { sampleMs = ms },
                    label = { Text("${ms}ms", fontSize = 12.sp) },
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        val overlayOk = vm.hasOverlayPermission(context)
        if (!overlayOk) {
            Text(
                "需要「显示在其他应用上层」权限。点击授权后返回本页再启动。",
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { vm.requestOverlay(context) },
                modifier = Modifier.fillMaxWidth().height(40.dp),
            ) { Text("去授权悬浮窗权限", fontSize = 13.sp) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        vm.start(sampleMs)
                        running = true
                    },
                    modifier = Modifier.weight(1f).height(40.dp),
                ) { Text("启动悬浮窗", fontSize = 13.sp) }
                OutlinedButton(
                    onClick = {
                        vm.stop()
                        running = false
                    },
                    modifier = Modifier.weight(1f).height(40.dp),
                ) { Text("停止", fontSize = 13.sp) }
            }
            if (running) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "运行中：常驻通知「X工具箱 悬浮窗运行中」，可从通知栏返回本页停止。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
