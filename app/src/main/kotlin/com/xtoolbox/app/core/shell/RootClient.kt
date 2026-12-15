package com.xtoolbox.app.core.shell

import android.content.pm.PackageManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Root 探测：两条路径。
 *  1. libsu：本应用自身拥有 su 权限（Magisk / KernelSU / APatch）；
 *  2. ShizukuX Root 模式：Shizuku 会话内 uid == 0（ShizukuX 以 root 启动服务时，
 *     仅 ShizukuX 服务端通过鉴权，原版 Shizuku / 魔改分支不纳入）。
 */
class RootClient(private val auth: ShizukuXAuth) {

    /** 是否具备 Root 能力（IO 线程调用） */
    suspend fun isRoot(): Boolean = withContext(Dispatchers.IO) {
        // 路径 1：libsu
        runCatching {
            if (Shell.getShell().isRoot) {
                return@withContext true
            }
        }

        // 路径 2：ShizukuX Root 模式
        runCatching {
            if (Shizuku.pingBinder() && auth.isShizukuXServer() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            ) {
                val p = Shizuku.newProcess(arrayOf("sh", "-c", "id -u"), null, null)
                val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
                p.waitFor()
                if (out == "0") {
                    return@withContext true
                }
            }
        }

        false
    }
}
