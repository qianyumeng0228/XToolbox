package com.xtoolbox.app.core.maintenance

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * 存储分析与清理（§3.2 存储与清理：存储分析、缓存清理、大文件、回收站与撤销）。
 *
 * 权限等级：ROOT（扫描 /data、清理）/ NORMAL（存储总览）。危险等级：L2（清理前预览 + 撤销）。
 * 安全模型（§6.2-18）：删除必须可撤销 → 清理统一「移动到回收站」而非 rm；
 * 运行中应用数据不得作为普通清理对象；系统目录不参与清理。
 */
class StorageManager(private val router: PrivilegeRouter) {

    data class StorageOverview(
        val totalBytes: Long?,
        val usedBytes: Long?,
        val freeBytes: Long?,
        val cacheCandidates: List<CacheCandidate>,
    )

    data class CacheCandidate(
        val packageName: String,
        val cacheBytes: Long?,
        val path: String,
    )

    data class LargeFile(
        val path: String,
        val sizeBytes: Long,
    )

    private val trashDir: String = "/sdcard/Android/data/com.xtoolbox.app/files/trash"

    /** 存储总览（df 解析，普通权限可读） */
    suspend fun overview(): StorageOverview {
        val res = router.execute(ShellCommand("df /data"), PrivilegeLevel.NORMAL)
        var total: Long? = null
        var used: Long? = null
        var free: Long? = null
        if (res.isSuccess) {
            val lines = res.stdout.lineSequence().toList()
            if (lines.size >= 2) {
                val parts = lines[1].trim().split(Regex("\\s+"))
                if (parts.size >= 4) {
                    total = parts[1].toLongOrNull()?.times(1024)
                    used = parts[2].toLongOrNull()?.times(1024)
                    free = parts[3].toLongOrNull()?.times(1024)
                }
            }
        }
        return StorageOverview(total, used, free, emptyList())
    }

    /** 扫描全部应用缓存大小（Root：du 逐包；预览用，只读） */
    suspend fun scanCaches(): List<CacheCandidate> {
        val packages = router.execute(ShellCommand("pm list packages -3"), PrivilegeLevel.SHIZUKU)
        if (!packages.isSuccess) return emptyList()
        val result = mutableListOf<CacheCandidate>()
        packages.stdout.lineSequence().mapNotNull { it.removePrefix("package:") }.forEach { pkg ->
            if (!pkg.matches(Regex("[a-zA-Z0-9._]+"))) return@forEach
            val size = runCatching {
                val r = router.execute(
                    ShellCommand("du -sk /data/data/$pkg/cache 2>/dev/null"),
                    PrivilegeLevel.ROOT,
                )
                if (r.isSuccess) r.stdout.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()?.times(1024)
                else null
            }.getOrNull()
            if (size != null && size > 0) {
                result += CacheCandidate(pkg, size, "/data/data/$pkg/cache")
            }
        }
        return result.sortedByDescending { it.cacheBytes ?: 0 }.take(200)
    }

    /** 清理选中应用的缓存（移动到回收站，可撤销） */
    suspend fun clearCacheToTrash(packageName: String): Outcome {
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) {
            return Outcome.Rejected("包名非法：$packageName", "BAD_PACKAGE")
        }
        val src = "/data/data/$packageName/cache"
        val dst = "$trashDir/cache_$packageName"
        val res = router.execute(
            ShellCommand("mkdir -p $trashDir && mv $src $dst 2>/dev/null"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) {
            return Outcome.Failure("清理失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
        }
        return Outcome.Success("$packageName 缓存已移入回收站（可撤销）")
    }

    /** 回收站还原（撤销入口） */
    suspend fun restoreFromTrash(packageName: String): Outcome {
        val dst = "$trashDir/cache_$packageName"
        val src = "/data/data/$packageName/cache"
        val res = router.execute(
            ShellCommand("rm -rf $src && mv $dst $src 2>/dev/null"),
            PrivilegeLevel.ROOT,
        )
        return if (res.isSuccess) Outcome.Success("已还原 $packageName 缓存")
        else Outcome.Failure("还原失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
    }

    /** 大文件扫描（Root：find 按阈值，默认 100MB） */
    suspend fun scanLargeFiles(minBytes: Long = 100L * 1024 * 1024): List<LargeFile> {
        val res = router.execute(
            ShellCommand("find /sdcard -type f -size +${minBytes / 1024}k -printf '%s %p\\n' 2>/dev/null"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return emptyList()
        return res.stdout.lineSequence().mapNotNull { line ->
            val space = line.indexOf(' ')
            if (space <= 0) return@mapNotNull null
            val size = line.substring(0, space).toLongOrNull() ?: return@mapNotNull null
            LargeFile(line.substring(space + 1), size)
        }.sortedByDescending { it.sizeBytes }.take(100).toList()
    }

    /** 删除大文件（移到回收站，可撤销；L2） */
    suspend fun moveLargeFileToTrash(path: String): Outcome {
        val name = path.substringAfterLast('/')
        val res = router.execute(
            ShellCommand("mkdir -p $trashDir && mv \"$path\" \"$trashDir/big_$name\" 2>/dev/null"),
            PrivilegeLevel.ROOT,
        )
        return if (res.isSuccess) Outcome.Success("已移入回收站：$name")
        else Outcome.Failure("移动失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
    }
}
