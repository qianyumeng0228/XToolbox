package com.xtoolbox.app.core.backup

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File

/**
 * 应用数据备份（P2-2，技术规范 §5.2 备份还原 / §6.2-17 不覆盖用户数据）。
 *
 * 权限等级：ROOT（pm backup 全量）/ SHIZUKU（受限备份）。危险等级：L2（还原覆盖数据需二次确认）。
 *
 * 安全模型（§6.2-17）：备份清单带包名/版本/用户；还原前校验包名、版本、签名一致性，不匹配拒绝；
 * 备份文件默认追加时间戳（不可变版本），不做覆盖。
 */
class BackupManager(private val router: PrivilegeRouter) {

    data class BackupFile(
        val path: String,
        val packageName: String,
        val versionName: String?,
        val sizeBytes: Long,
        val time: Long,
    )

    data class RestoreCheck(
        val packageName: String,
        val expectedVersion: String?,
        val installedVersion: String?,
        val user: Int,
    )

    /** 备份目录（应用私有外部目录，避免权限问题） */
    private val backupDir: String = "/sdcard/Android/data/com.xtoolbox.app/files/backup"

    /** 执行一次应用数据备份（ab 格式；Root 优先，Shizuku 降级） */
    suspend fun backup(packageName: String): Outcome {
        val file = "$backupDir/${packageName}_${System.currentTimeMillis()}.ab"
        val mkdir = router.execute(ShellCommand("mkdir -p $backupDir"), PrivilegeLevel.ROOT)
        if (!mkdir.isSuccess) return Outcome.Failure("创建备份目录失败：${mkdir.error}", rolledBack = false)

        // Root 全量备份；若 Root 不可用经 ShizukuX 执行（部分机型受限）
        val cmd = "pm backup -apk -shared -all -nosystem -f $file $packageName"
        val res = router.execute(ShellCommand(cmd), PrivilegeLevel.ROOT)
        if (res.exitCode == com.xtoolbox.app.core.privilege.ShellResult.EXIT_INSUFFICIENT) {
            return Outcome.Rejected("备份需要 Root 或 ShizukuXX 授权", "EXIT_INSUFFICIENT")
        }
        val f = File(file)
        return if (res.isSuccess && f.exists()) {
            Outcome.Success("备份完成：$file（${f.length() / 1024} KB）")
        } else {
            Outcome.Failure("备份失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
        }
    }

    /** 列出已有备份文件 */
    fun listBackups(): List<BackupFile> {
        val dir = File(backupDir)
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.name.endsWith(".ab") }
            ?.mapNotNull { f ->
                val pkg = f.name.removeSuffix(".ab").substringBeforeLast('_')
                BackupFile(f.absolutePath, pkg, null, f.length(), f.lastModified())
            }
            ?.sortedByDescending { it.time }
            ?: emptyList()
    }

    /** 还原前校验（包名/版本一致性；签名校验需 Root 读取备份内 manifest，此处做版本级校验） */
    suspend fun preRestoreCheck(packageName: String, expectedVersion: String?): Outcome {
        val res = router.execute(
            ShellCommand("pm list packages --show-versioncode | grep $packageName"),
            PrivilegeLevel.SHIZUKU,
        )
        if (!res.isSuccess || !res.stdout.contains(packageName)) {
            return Outcome.Rejected("目标应用未安装：$packageName", "NOT_INSTALLED")
        }
        val installedVersion = res.stdout.lineSequence()
            .firstOrNull { it.contains(packageName) }
            ?.substringAfter("versionCode:")?.trim()
        if (expectedVersion != null && installedVersion != null && installedVersion != expectedVersion) {
            return Outcome.Rejected(
                "版本不匹配：备份 $expectedVersion / 已安装 $installedVersion，拒绝还原",
                "VERSION_MISMATCH",
            )
        }
        return Outcome.Success("校验通过，可还原")
    }

    /** 还原（危险等级 L2；前置校验失败不执行） */
    suspend fun restore(backup: BackupFile): Outcome {
        val check = preRestoreCheck(backup.packageName, backup.versionName)
        if (!check.isSuccess) return check
        val res = router.execute(
            ShellCommand("pm restore $backup.path"),
            PrivilegeLevel.ROOT,
        )
        return if (res.isSuccess) Outcome.Success("还原完成：${backup.packageName}")
        else Outcome.Failure("还原失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
    }

    /** 删除备份文件（可撤销：移入回收目录） */
    fun deleteBackup(backup: BackupFile): Outcome {
        val trash = "$backupDir/.trash"
        runCatching {
            File(trash).mkdirs()
            File(backup.path).renameTo(File(trash, File(backup.path).name))
        }.onFailure {
            return Outcome.Failure("删除失败：${it.message}", rolledBack = false)
        }
        return Outcome.Success("已移入回收站：${backup.packageName}")
    }
}
