package com.xtoolbox.app.core.shell

import android.content.Context
import android.content.pm.PackageManager
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
/**
 * ShizukuX 客户端：封装 binder 连接、授权申请与进程执行。
 *
 * 兼容性说明：ShizukuX Drop-In 替换版与原版同包名（moe.shizuku.privileged.api），
 * 本客户端基于 [ShizukuXAuth] 做专属鉴权——只接受 ShizukuX 服务端的 shell 授权，
 * 原版 Shizuku / 魔改分支 / 独立 Dhizuku 一律视为未就绪。
 */
class ShizukuClient(private val context: Context, private val auth: ShizukuXAuth = ShizukuXAuth(context)) {

    private val resultListeners = CopyOnWriteArrayList<(Int, Boolean) -> Unit>()

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        val granted = grantResult == PackageManager.PERMISSION_GRANTED
        resultListeners.forEach { it(requestCode, granted) }
    }

    init {
        try {
            Shizuku.addRequestPermissionResultListener(permissionListener)
        } catch (_: Throwable) {
            // 应用进程被 Shizuku 管理端拉起失败时静默，后续 isReady() 会如实返回 false
        }
    }

    /** binder 已连接 且 服务端为 ShizukuX 且 本应用已获授权（ShizukuX 专属鉴权） */
    fun isReady(): Boolean = auth.isShizukuXReady()

    /** 申请授权（需在 Activity 内调用，结果异步回调）；非 ShizukuX 服务端直接拒绝 */
    fun requestPermission(requestCode: Int, onResult: (Boolean) -> Unit) {
        if (isReady()) {
            onResult(true)
            return
        }
        if (!auth.isShizukuXServer()) {
            onResult(false)
            return
        }
        resultListeners += { code, granted -> if (code == requestCode) onResult(granted) }
        try {
            Shizuku.requestPermission(requestCode)
        } catch (_: Throwable) {
            onResult(false)
        }
    }

    /** 以 shell 身份执行命令 */
    suspend fun exec(command: ShellCommand): ShellResult = withContext(Dispatchers.IO) {        if (!isReady()) {
            return@withContext ShellResult.insufficient(PrivilegeLevel.SHIZUKU, PrivilegeLevel.NORMAL)
        }
        val process = try {
            Shizuku.newProcess(arrayOf("sh", "-c", command.raw), null, null)
        } catch (e: Throwable) {
            return@withContext ShellResult(
                error = "ShizukuX 进程创建失败：${e.message}",
                exitCode = -4,
            )
        }
        val stdout = process.inputStream.bufferedReader().use { it.readText() }
        val stderr = process.errorStream.bufferedReader().use { it.readText() }
        val finished = try {
            process.waitForTimeout(command.timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!finished) {
            process.destroy()
            return@withContext ShellResult(
                stdout = stdout, stderr = stderr, exitCode = -1,
                error = "命令执行超时（${command.timeoutMs}ms）",
                privilege = PrivilegeLevel.SHIZUKU,
            )
        }
        ShellResult(
            stdout = stdout, stderr = stderr,
            exitCode = process.exitValue(),
            privilege = PrivilegeLevel.SHIZUKU,
        )
    }

    /**
     * 打开一个持久的交互式 shell 会话（终端 / rish 等价）。
     * 未就绪或创建失败时返回 null；调用方负责销毁。
     */
    fun openShell(): ShizukuRemoteProcess? {
        if (!isReady()) return null
        return try {
            Shizuku.newProcess(arrayOf("sh"), null, null)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 直接启动一个外部命令进程（不经 shell 包装，避免命令注入面）。
     * 未就绪或创建失败时返回 null；调用方负责销毁。
     */
    @Suppress("DEPRECATION") // ShizukuX 13.1.0-plus 保留公开进程 API（newProcess）
    fun openProcess(cmd: Array<String>): ShizukuRemoteProcess? {
        if (!isReady()) return null
        return try {
            Shizuku.newProcess(cmd, null, null)
        } catch (_: Throwable) {
            null
        }
    }
}
