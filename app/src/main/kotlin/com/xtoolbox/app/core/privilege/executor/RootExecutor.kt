package com.xtoolbox.app.core.privilege.executor

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import com.xtoolbox.app.core.shell.RootClient
import com.xtoolbox.app.core.shell.ShizukuClient
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * Root 执行器：以 UID 0 执行命令。
 *
 * 双机制：
 *  1. libsu（Magisk / KernelSU / APatch 授权本应用）—— 执行前先验证 id -u == 0，
 *     防止 isRoot() 经其他路径判定为 Root 而 libsu 实际未提权时命令降级到应用身份
 *     （应用身份会被 SELinux 拒绝读 kgsl/devfreq 等 vendor 节点）。
 *  2. ShizukuX root 模式兜底：isRoot() 经 ShizukuX 服务端 root 会话判定时，
 *     由服务端进程执行命令（仅限 ShizukuX 专属鉴权通过，拒绝原版 Shizuku / 魔改分支绕过）。
 */
class RootExecutor(
    private val rootClient: RootClient,
    private val shizukuClient: ShizukuClient,
) : Executor {
    override val level: PrivilegeLevel = PrivilegeLevel.ROOT

    override suspend fun run(command: ShellCommand): ShellResult = withContext(Dispatchers.IO) {
        if (!rootClient.isRoot()) {
            return@withContext ShellResult.insufficient(PrivilegeLevel.ROOT, PrivilegeLevel.SHIZUKU)
        }
        // 1) libsu：仅真正提权为 uid 0 时使用
        val libsu = runCatching {
            val idRes = Shell.sh("id -u").exec()
            if (idRes.getCode() == 0 && idRes.getOut().firstOrNull()?.trim() == "0") {
                val res = Shell.sh(command.raw).exec()
                ShellResult(
                    stdout = res.getOut().joinToString("\n"),
                    stderr = res.getErr().joinToString("\n"),
                    exitCode = res.getCode(),
                    privilege = PrivilegeLevel.ROOT,
                )
            } else {
                null
            }
        }.getOrNull()
        if (libsu != null) return@withContext libsu
        // 2) ShizukuX root 模式兜底（仅 ShizukuX 专属鉴权通过时）
        if (shizukuClient.isReady()) {
            val proc = try {
                Shizuku.newProcess(arrayOf("sh", "-c", command.raw), null, null)
            } catch (e: Throwable) {
                return@withContext ShellResult(
                    error = "Root 执行失败：${e.message}",
                    exitCode = -4,
                    privilege = PrivilegeLevel.ROOT,
                )
            }
            val stdout = proc.inputStream.bufferedReader().use { it.readText() }
            val stderr = proc.errorStream.bufferedReader().use { it.readText() }
            val finished = try {
                proc.waitForTimeout(command.timeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                false
            }
            if (!finished) {
                proc.destroy()
                return@withContext ShellResult(
                    stdout = stdout, stderr = stderr, exitCode = -1,
                    error = "命令执行超时（${command.timeoutMs}ms）",
                    privilege = PrivilegeLevel.ROOT,
                )
            }
            return@withContext ShellResult(
                stdout = stdout, stderr = stderr,
                exitCode = proc.exitValue(),
                privilege = PrivilegeLevel.ROOT,
            )
        }
        ShellResult.insufficient(PrivilegeLevel.ROOT, PrivilegeLevel.SHIZUKU)
    }
}
