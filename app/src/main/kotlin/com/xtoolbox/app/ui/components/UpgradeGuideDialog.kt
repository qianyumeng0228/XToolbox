package com.xtoolbox.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.xtoolbox.app.core.privilege.PrivilegeLevel

/**
 * 权限升级引导：功能要求 XX 档，当前不足时弹出。
 * 原则：先定级、先引导，而不是点击后才报错（设计铁律之一）。
 */
@Composable
fun UpgradeGuideDialog(
    needed: PrivilegeLevel,
    current: PrivilegeLevel,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("需要 ${needed.label} 权限") },
        text = {
            Text(
                buildString {
                    appendLine("「${needed.label}」可解锁该功能的完整能力。")
                    appendLine()
                    when (needed) {
                        PrivilegeLevel.SHIZUKU -> append(
                            "① 安装 ShizukuX（本工具箱仅接受 ShizukuX 服务端）\n" +
                                "② 开启开发者选项 → 无线调试（或电脑端 adb pair）\n" +
                                "③ 返回本应用，点击授权"
                        )
                        PrivilegeLevel.DEVICE_OWNER -> append(
                            "在 ShizukuX 中激活设备所有者（DO）后，回到本应用借权授权。\n" +
                                "（仅接受 ShizukuX 内置 DO，原版 Shizuku / 独立 Dhizuku 不适用）"
                        )
                        PrivilegeLevel.ROOT -> append(
                            "安装 Magisk / KernelSU / APatch 并授予本应用 Root 权限。\n" +
                                "当前设备最高权限：${current.label}"
                        )
                        PrivilegeLevel.NORMAL -> append("该功能在普通模式下即可使用。")
                    }
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
        dismissButton = if (actionLabel != null && onAction != null) {
            {
                TextButton(onClick = onAction) { Text(actionLabel) }
            }
        } else {
            null
        },
    )
}
