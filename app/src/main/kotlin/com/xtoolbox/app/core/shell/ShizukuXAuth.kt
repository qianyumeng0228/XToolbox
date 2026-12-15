package com.xtoolbox.app.core.shell

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuXAPI

/**
 * ShizukuX 专属鉴权（X 工具箱与 ShizukuX 联动）。
 *
 * 只接受 ShizukuX 服务端的 shell 授权与设备所有者（DO）借权；
 * 拒绝原版 Shizuku、未实现增强 API 的魔改分支、以及独立 Dhizuku。
 *
 * 判定（全部满足才算通过）：
 *  1. binder 已连接（Shizuku.pingBinder）；
 *  2. 增强 API 事务应答（BINDER_TRANSACTION_isCustomApiEnabled = 10002，
 *     仅 ShizukuX 构建实现）——原版 Shizuku / 一般魔改分支直接返回 false；
 *  3. 服务端包名白名单加固：服务端 uid 对应包名必须属于 ShizukuX 形态
 *     （Drop-In 替换版 moe.shizuku.privileged.api 或兼容中心形态 xyz.shizuku.extra.api）。
 *     若 uid 无法解析出包名（特殊 uid 场景），不因此误伤，交由第 2 条判定。
 *
 * 设备所有者借权仅经 ShizukuX 服务端的内置 DO Binder（事务 10003）获取，
 * 独立 Dhizuku 应用不在任何调用路径上。
 */
class ShizukuXAuth(private val context: Context) {

    /** ShizukuX 服务端形态包名白名单 */
    private val allowedServerPackages = setOf(
        "moe.shizuku.privileged.api", // ShizukuX Drop-In（与原版同包名，靠 10002 事务区分）
        "xyz.shizuku.extra.api",      // ShizukuX 兼容中心形态
    )

    /** 服务端是 ShizukuX：增强 API 事务应答为真 */
    fun isShizukuXServer(): Boolean = runCatching {
        Shizuku.pingBinder() && ShizukuXAPI.isEnhancedApiSupported()
    }.getOrDefault(false)

    /** 服务端包名通过白名单（防魔改分支伪造增强 API）；特殊 uid（root 模式 uid 0）不误伤，交由事务判定 */
    fun serverPackageAllowed(): Boolean = runCatching {
        val uid = Shizuku.getUid()
        if (uid <= 0) return@runCatching true // ShizukuX root 模式 uid 为 0/特殊值，10002 事务已确认服务端
        val pkgs = context.packageManager.getPackagesForUid(uid)
        if (pkgs.isNullOrEmpty()) return@runCatching true // 特殊 uid 无法解析，交给事务判定
        pkgs.any { it in allowedServerPackages }
    }.getOrDefault(false)

    /** 完整鉴权：ShizukuX 服务端 + 包名白名单 + 本应用已获授权 */
    fun isShizukuXReady(): Boolean = runCatching {
        isShizukuXServer() && serverPackageAllowed() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /** 设备所有者借权：仅当服务端为 ShizukuX 且其内置 DO Binder 可用（拒绝独立 Dhizuku） */
    fun deviceOwnerAvailable(): Boolean = runCatching {
        isShizukuXReady() && ShizukuXAPI.Dhizuku.getBinder() != null
    }.getOrDefault(false)
}
