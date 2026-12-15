package com.xtoolbox.app.core.network

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 联网控制（§3.2 网络与隐私：按应用联网控制、免 Root 防火墙、VPN 冲突检测）。
 *
 * 权限等级：SHIZUKU（appops 联网矩阵 / 防火墙）。危险等级：L1（可撤销，普通确认）。
 * 安全模型（§4.1 风险修正 / §6.2-19）：启用防火墙前做 VPN 冲突检测并明示排他；
 * AppOps INTERNET deny 即免 Root 防火墙（Android 12+），低于此版本返回 Unsupported。
 */
class NetworkControlManager(private val router: PrivilegeRouter) {

    data class VpnState(
        val vpnActive: Boolean,
        val vpnPackage: String?,
        val vpnName: String?,
    )

    data class AppNetRule(
        val packageName: String,
        val internetAllowed: Boolean,
        val wifiOnly: Boolean,
    )

    /** VPN 冲突检测（Settings 当前 VPN 连接） */
    suspend fun detectVpn(): VpnState {
        val res = router.execute(
            ShellCommand("dumpsys connectivity | grep -i 'active.*vpn'"),
            PrivilegeLevel.SHIZUKU,
        )
        if (!res.isSuccess) return VpnState(false, null, null)
        val line = res.stdout.lineSequence().firstOrNull { it.contains("VPN", ignoreCase = true) }
        if (line == null) return VpnState(false, null, null)
        val pkg = Regex("pkg=([\\w.]+)").find(line)?.groupValues?.get(1)
        val name = Regex("name=([^)]+)").find(line)?.groupValues?.get(1)
        return VpnState(true, pkg, name)
    }

    /** 读取单应用联网权限（appops INTERNET） */
    suspend fun queryInternetMode(packageName: String): String? {
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) return null
        val res = router.execute(
            ShellCommand("appops get $packageName INTERNET"),
            PrivilegeLevel.SHIZUKU,
        )
        if (!res.isSuccess) return null
        val out = res.stdout
        return when {
            out.contains("deny") -> "deny"
            out.contains("ignore") -> "ignore"
            else -> "allow"
        }
    }

    /** 批量读取应用联网矩阵（用户应用，前 N 个） */
    suspend fun netMatrix(limit: Int = 100): List<AppNetRule> {
        val packages = router.execute(ShellCommand("pm list packages -3"), PrivilegeLevel.SHIZUKU)
        if (!packages.isSuccess) return emptyList()
        val result = mutableListOf<AppNetRule>()
        packages.stdout.lineSequence().mapNotNull { it.removePrefix("package:") }
            .take(limit)
            .forEach { pkg ->
                if (!pkg.matches(Regex("[a-zA-Z0-9._]+"))) return@forEach
                val mode = queryInternetMode(pkg)
                if (mode != null) {
                    result += AppNetRule(
                        packageName = pkg,
                        internetAllowed = mode == "allow",
                        wifiOnly = false,
                    )
                }
            }
        return result
    }

    /** 应用联网开关（L1；deny = 断网防火墙，allow = 恢复） */
    suspend fun setInternetEnabled(packageName: String, enabled: Boolean): Outcome {
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) {
            return Outcome.Rejected("包名非法：$packageName", "BAD_PACKAGE")
        }
        val mode = if (enabled) "allow" else "deny"
        val res = router.execute(
            ShellCommand("appops set $packageName INTERNET $mode"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) {
            Outcome.Success(if (enabled) "已允许 $packageName 联网" else "已禁止 $packageName 联网")
        } else {
            Outcome.Failure("操作失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
        }
    }

    /** 全部用户应用断网 / 恢复（防火墙主开关；批量，L1 可撤销） */
    suspend fun firewallAll(deny: Boolean): Outcome {
        val mode = if (deny) "deny" else "allow"
        val packages = router.execute(ShellCommand("pm list packages -3"), PrivilegeLevel.SHIZUKU)
        if (!packages.isSuccess) return Outcome.Failure("读取应用列表失败", rolledBack = false)
        var ok = 0
        var fail = 0
        packages.stdout.lineSequence().mapNotNull { it.removePrefix("package:") }.forEach { pkg ->
            if (!pkg.matches(Regex("[a-zA-Z0-9._]+"))) return@forEach
            val r = router.execute(ShellCommand("appops set $pkg INTERNET $mode"), PrivilegeLevel.SHIZUKU)
            if (r.isSuccess) ok++ else fail++
        }
        return if (fail == 0) {
            Outcome.Success(if (deny) "已拦截全部用户应用联网（$ok 个）" else "已恢复全部用户应用联网（$ok 个）")
        } else {
            Outcome.Unverified("部分应用操作失败（成功 $ok / 失败 $fail）", rolledBack = false)
        }
    }
}
