package com.xtoolbox.app.core.net

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * hosts 管理（P2-3，技术规范 §4.2 AdAway 参考思路 / §6.2-19 网络控制明示排他）。
 *
 * 权限等级：ROOT（写 hosts）/ NORMAL（读）。危险等级：L2（写入系统 hosts 影响全站解析，二次确认）。
 * 安全模型：写前完整备份原 hosts；追加源后校验语法（解析行数）；「恢复备份」一键还原；
 * 与 VPN / 本地 DNS 的排他关系在 UI 明示（§6.2-19）。
 */
class HostsManager(private val router: PrivilegeRouter) {

    data class HostsInfo(
        val readable: Boolean,
        val writable: Boolean,
        val lineCount: Int,
        val entryCount: Int,   // 非注释非空行
    )

    private val hostsFile: String = PathCandidates.hostsFile
    private val backupFile: String = "/data/local/tmp/hosts.bak" // Root 写入前备份

    /** 读取 hosts（普通可读；不可读返回 null） */
    fun readHosts(): String? = runCatching {
        File(hostsFile).readText()
    }.getOrNull()

    /** 探测：可读 / 可写（经 Root 测试写入权限，不实际写入） */
    suspend fun probe(): HostsInfo {
        val text = readHosts()
        val readable = text != null
        val lineCount = text?.lines()?.size ?: 0
        val entryCount = text?.lines()?.count { it.isNotBlank() && !it.trimStart().startsWith("#") } ?: 0
        val writable = runCatching {
            val res = router.execute(
                ShellCommand("test -w $hostsFile && echo OK"),
                PrivilegeLevel.ROOT,
            )
            res.isSuccess && res.stdout.contains("OK")
        }.getOrDefault(false)
        return HostsInfo(readable, writable, lineCount, entryCount)
    }

    /** 追加广告源（写前备份；危险等级 L2） */
    suspend fun appendEntries(entries: List<String>): Outcome {
        if (entries.isEmpty()) return Outcome.Rejected("无有效条目", "EMPTY")
        // 备份原 hosts
        val bak = router.execute(ShellCommand("cp $hostsFile $backupFile"), PrivilegeLevel.ROOT)
        if (!bak.isSuccess) return Outcome.Failure("备份 hosts 失败，已中止", rolledBack = false)

        val lines = entries.filter { it.isNotBlank() }
        // 逐项校验：仅允许 "IP hostname" 格式
        val invalid = lines.firstOrNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            parts.size != 2 || !parts[0].matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")) ||
                !parts[1].matches(Regex("[a-zA-Z0-9.-]+"))
        }
        if (invalid != null) return Outcome.Rejected("非法 hosts 行：$invalid", "BAD_ENTRY")
        val sanitized = lines.joinToString("\n") { it.trim() }

        val res = router.execute(
            ShellCommand("printf '%s\\n' \"$sanitized\" >> $hostsFile"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) {
            restoreBackup()
            return Outcome.Failure("写入失败，已还原备份", rolledBack = true)
        }
        return Outcome.Success("已追加 ${lines.size} 条规则")
    }

    /** 恢复备份（回滚入口） */
    suspend fun restoreBackup(): Outcome {
        val res = router.execute(
            ShellCommand("cp $backupFile $hostsFile"),
            PrivilegeLevel.ROOT,
        )
        return if (res.isSuccess) Outcome.Success("已恢复备份的 hosts")
        else Outcome.Failure("恢复失败：${res.error}", rolledBack = false)
    }

    /** 清空并写入新 hosts（危险等级 L2） */
    suspend fun replaceAll(content: String): Outcome {
        val bak = router.execute(ShellCommand("cp $hostsFile $backupFile"), PrivilegeLevel.ROOT)
        if (!bak.isSuccess) return Outcome.Failure("备份失败，已中止", rolledBack = false)
        val res = router.execute(
            ShellCommand("printf '%s' \"$content\" > $hostsFile"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) {
            restoreBackup()
            return Outcome.Failure("写入失败，已还原备份", rolledBack = true)
        }
        return Outcome.Success("hosts 已更新")
    }
}
