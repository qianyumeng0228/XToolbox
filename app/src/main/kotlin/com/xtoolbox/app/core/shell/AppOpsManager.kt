package com.xtoolbox.app.core.shell

import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * AppOps（应用操作权限）管理器：封装 `appops` shell 命令。
 *
 * 读取：`appops get <pkg>` 解析 `OP_XXX` 条目与其 `mode=`（兼容同行与换行两种格式）；
 * 写入：`appops set <pkg> OP_XXX <mode>`。
 * 需要 Shizuku shell（UID 2000）权限，本类不检查权限，由调用方走 Router。
 */
class AppOpsManager(private val shizukuClient: ShizukuClient) {

    /** 常用且对用户有意义的操作（避免堆出 100+ 项） */
    val commonOps: List<String> = listOf(
        "CAMERA", "RECORD_AUDIO", "FINE_LOCATION", "COARSE_LOCATION",
        "POST_NOTIFICATION", "READ_CONTACTS", "READ_PHONE_STATE",
        "CALL_PHONE", "READ_SMS", "RECEIVE_SMS",
        "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "SYSTEM_ALERT_WINDOW",
        "REQUEST_INSTALL_PACKAGES", "VIBRATE", "READ_CLIPBOARD",
    )

    data class OpEntry(val op: String, val mode: String) {
        val modeLabel: String get() = when (mode) {
            "allow" -> "允许"
            "deny" -> "拒绝"
            "ignore" -> "忽略"
            "default" -> "默认"
            "fg" -> "前台"
            else -> mode
        }
    }

    /**
     * 查询某应用全部常用 AppOps。
     * 逐 op 单查：MIUI 的全量 `appops get` 输出含附加段（allow 生效列表），
     * 会干扰显式模式判断；单 op 查询输出 `Uid mode: OP: mode`，Uid mode 为权威。
     */
    suspend fun getOps(packageName: String): List<OpEntry> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<OpEntry>()
        for (op in commonOps) {
            val mode = getOpMode(packageName, op)
            if (mode != null) entries += OpEntry(op, mode)
        }
        entries
    }

    /**
     * 查询单个操作的实际模式（写后回读验证用）。
     * 单 op 输出形如 `Uid mode: VIBRATE: deny`（权威显式模式）；
     * 若无非 Uid mode 行则回退第一个普通行。
     */
    suspend fun getOpMode(packageName: String, op: String): String? = withContext(Dispatchers.IO) {
        val res = shizukuClient.exec(ShellCommand("appops get $packageName $op"))
        if (!res.isSuccess) return@withContext null
        val lines = res.stdout.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

        // 1) Uid mode 行（可能内联 op）：`Uid mode: VIBRATE: deny`
        val uidLine = lines.firstOrNull { it.startsWith("Uid mode:") }
        if (uidLine != null) {
            val rest = uidLine.removePrefix("Uid mode:").trim()
            val mode = rest.substringAfter(':', "")
                .trim().takeWhile { it.isLetterOrDigit() || it == '_' }
            if (mode.isNotEmpty()) return@withContext mode
        }
        // 2) 回退：第一个普通行
        val line = lines.firstOrNull { !it.startsWith("Uid mode:") && !it.startsWith("Package:") }
            ?: return@withContext null
        line.substringAfter(':', "").trim().takeWhile { it.isLetterOrDigit() || it == '_' }
            .ifEmpty { null }
    }

    /** 设置单个操作的模式，返回执行结果 */
    suspend fun setOp(packageName: String, op: String, mode: String): ShellResult =
        shizukuClient.exec(ShellCommand("appops set $packageName $op $mode"))
}
