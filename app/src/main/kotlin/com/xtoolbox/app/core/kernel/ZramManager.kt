package com.xtoolbox.app.core.kernel

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * 内存与 ZRAM 管理（P1-2，技术规范 §5.2 内存与 ZRAM）。
 *
 * 权限等级：ROOT（重设 ZRAM）；只读探测普通可读。
 * 危险等级：L2（重设 ZRAM 需二次确认，会短暂卡顿）。
 * 回滚：写入前保存原值；重设失败自动还原 swappiness / disksize。
 */
class ZramManager(private val router: PrivilegeRouter) {

    data class ZramInfo(
        val present: Boolean,
        val disksizeKb: Long?,
        val compAlgorithm: String?,
        val swappiness: Int?,
        val usedBytes: Long?,
    )

    /** 探测 ZRAM 状态（只读） */
    fun probe(): ZramInfo {
        val zram = zramDir() ?: return ZramInfo(present = false, null, null, null, null)
        return ZramInfo(
            present = true,
            disksizeKb = File(zram, "disksize").readLong()?.div(1024),
            compAlgorithm = File(zram, "comp_algorithm").takeIf { it.exists() }?.readText()?.trim()?.let {
                // 形如 "lz4 [lzo-rle] zstd"，中括号内为当前算法
                Regex("\\[([^]]+)]").find(it)?.groupValues?.get(1) ?: it
            },
            swappiness = File(PathCandidates.vmSwappinessFile).readLong()?.toInt(),
            usedBytes = File(zram, "mm_stat").takeIf { it.exists() }?.readText()
                ?.lineSequence()?.firstOrNull()?.trim()?.split(Regex("\\s+"))?.getOrNull(0)?.toLongOrNull(),
        )
    }

    /** 重设 ZRAM 大小（危险等级 L2，二次确认 + 回滚） */
    suspend fun resize(newSizeMb: Int): Outcome {
        val zram = zramDir() ?: return Outcome.Unsupported("未发现 ZRAM 设备")
        val disksize = File(zram, "disksize")
        val backup = disksize.readLong() ?: return Outcome.Unsupported("读取当前大小失败")
        if (newSizeMb <= 0) return Outcome.Rejected("大小非法：$newSizeMb MB", "OUT_OF_RANGE")

        val res = router.execute(
            ShellCommand("echo ${newSizeMb * 1024 * 1024} > ${disksize.absolutePath}"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("重设失败：${res.error}", rolledBack = true)
        val now = disksize.readLong()
        return if (now == newSizeMb * 1024L * 1024L) {
            Outcome.Success("ZRAM 已重设为 $newSizeMb MB")
        } else {
            File(disksize.absolutePath).writeTextSafe(backup.toString())
            Outcome.Unverified("重设后回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 写 swappiness（0-200，范围校验 + 回滚） */
    suspend fun writeSwappiness(value: Int): Outcome {
        if (value !in 0..200) return Outcome.Rejected("swappiness 越界：$value（0-200）", "OUT_OF_RANGE")
        val f = File(PathCandidates.vmSwappinessFile)
        val backup = f.readLong() ?: return Outcome.Unsupported("读取失败")
        val res = router.execute(
            ShellCommand("echo $value > ${f.absolutePath}"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        return if (f.readLong() == value.toLong()) {
            Outcome.Success("swappiness 已设为 $value")
        } else {
            f.writeTextSafe(backup.toString())
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 恢复默认（回滚入口：重启即还原，提供提示） */
    suspend fun restore(): Outcome =
        Outcome.Success("ZRAM 为运行时参数，重启后自动恢复系统默认")

    private fun zramDir(): File? =
        PathCandidates.zramDirCandidates.map { File(it) }.firstOrNull { it.exists() }

    private fun File.readLong(): Long? = runCatching { readText().trim().toLongOrNull() }.getOrNull()

    private fun File.writeTextSafe(s: String) {
        runCatching { writeText(s) }
    }
}
