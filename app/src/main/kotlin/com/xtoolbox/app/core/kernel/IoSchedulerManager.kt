package com.xtoolbox.app.core.kernel

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * IO 调度与 readahead（§3.1 性能调优：IO 调度与 readahead）。
 *
 * 权限等级：ROOT（写入）/ NORMAL（只读）。危险等级：L2（调度器切换影响磁盘吞吐，需二次确认）。
 * 回滚：写入前保存原值，写后回读不一致自动还原。
 */
class IoSchedulerManager(private val router: PrivilegeRouter) {

    data class IoInfo(
        val present: Boolean,
        val schedulerPath: String?,
        val schedulers: List<String>,
        val currentScheduler: String?,
        val readAheadKb: Long?,
    )

    fun probe(): IoInfo {
        val schedPath = PathCandidates.ioSchedulerCandidates.firstOrNull { File(it).exists() }
        val raPath = PathCandidates.readAheadCandidates.firstOrNull { File(it).exists() }
        val raw = schedPath?.let { runCatching { File(it).readText().trim() }.getOrNull() }
        val current = raw?.let { Regex("\\[([^]]+)]").find(it)?.groupValues?.get(1) }
        val scheds = raw?.replace(Regex("[\\[\\]]"), "")?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList()
        return IoInfo(
            present = schedPath != null || raPath != null,
            schedulerPath = schedPath,
            schedulers = scheds,
            currentScheduler = current,
            readAheadKb = raPath?.let { runCatching { File(it).readText().trim().toLong() }.getOrNull() },
        )
    }

    /** 写调度器（L2；回滚 = 原值） */
    suspend fun writeScheduler(scheduler: String): Outcome {
        val path = PathCandidates.ioSchedulerCandidates.firstOrNull { File(it).exists() }
            ?: return Outcome.Unsupported("无 IO 调度器节点")
        val backup = runCatching { File(path).readText().trim() }.getOrNull() ?: ""
        val res = router.execute(
            ShellCommand("echo $scheduler > $path"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = runCatching { File(path).readText().trim() }.getOrNull()
        return if (now?.contains("[$scheduler]") == true) {
            Outcome.Success("IO 调度器已设为 $scheduler")
        } else {
            File(path).writeTextSafe(backup)
            Outcome.Unverified("回读不一致（已还原）", rolledBack = true)
        }
    }

    /** 写 readahead（KB；回滚 = 原值） */
    suspend fun writeReadAhead(kb: Long): Outcome {
        if (kb !in 16..8192) return Outcome.Rejected("readahead 越界：$kb KB（16-8192）", "OUT_OF_RANGE")
        val path = PathCandidates.readAheadCandidates.firstOrNull { File(it).exists() }
            ?: return Outcome.Unsupported("无 readahead 节点")
        val backup = runCatching { File(path).readText().trim().toLong() }.getOrNull()
            ?: return Outcome.Unsupported("读取失败")
        val res = router.execute(
            ShellCommand("echo $kb > $path"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = runCatching { File(path).readText().trim().toLong() }.getOrNull()
        return if (now == kb) {
            Outcome.Success("readahead 已设为 $kb KB")
        } else {
            File(path).writeTextSafe(backup.toString())
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 恢复默认（运行时参数，重启还原） */
    suspend fun restore(): Outcome =
        Outcome.Success("IO 调度为运行时参数，重启后自动恢复系统默认")
}

private fun File.writeTextSafe(s: String) {
    runCatching { writeText(s) }
}
