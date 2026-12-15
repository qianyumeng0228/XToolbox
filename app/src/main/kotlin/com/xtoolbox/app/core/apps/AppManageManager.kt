package com.xtoolbox.app.core.apps

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 应用治理增强（§3.1 应用治理：卸载 / 隐藏 / 降级安装）。
 *
 * 分级：卸载 L3（用户数据不可逆，二次确认）；隐藏 L2（disable-user，可恢复）；降级安装 L3。
 * 权限等级：卸载 / 隐藏走 SHIZUKU（pm）；降级安装需 APK 路径 + Shizuku/Root。
 * 安全模型：卸载前提示数据不可逆；隐藏提供恢复；降级安装校验签名一致性（pm 自带校验，失败明确报错）。
 */
class AppManageManager(private val router: PrivilegeRouter) {

    /** 卸载应用（L3：保留系统更新许可与数据说明） */
    suspend fun uninstall(packageName: String): Outcome {
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) {
            return Outcome.Rejected("包名非法：$packageName", "BAD_PACKAGE")
        }
        val res = router.execute(
            ShellCommand("pm uninstall --user 0 $packageName"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess && res.stdout.contains("Success")) {
            Outcome.Success("已卸载 $packageName（用户 0）")
        } else if (res.stdout.contains("not installed")) {
            Outcome.Unsupported("应用未安装：$packageName")
        } else {
            Outcome.Failure("卸载失败：${res.error ?: res.stdout.take(120)}", rolledBack = false)
        }
    }

    /** 隐藏应用（L2：disable-user；回滚 = [unhide]） */
    suspend fun hide(packageName: String): Outcome {
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) {
            return Outcome.Rejected("包名非法：$packageName", "BAD_PACKAGE")
        }
        val res = router.execute(
            ShellCommand("pm disable-user --user 0 $packageName"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) Outcome.Success("已隐藏 $packageName")
        else Outcome.Failure("隐藏失败：${res.error ?: res.stdout.take(120)}", rolledBack = false)
    }

    /** 取消隐藏（回滚） */
    suspend fun unhide(packageName: String): Outcome {
        val res = router.execute(
            ShellCommand("pm enable --user 0 $packageName"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) Outcome.Success("已恢复显示 $packageName")
        else Outcome.Failure("恢复失败：${res.error ?: res.stdout.take(120)}", rolledBack = false)
    }

    /** 降级安装（L3：需 APK 路径，--downgrade 显式开启；签名不一致由 pm 拒绝并报错） */
    suspend fun installDowngrade(apkPath: String, packageName: String): Outcome {
        if (!apkPath.startsWith("/")) return Outcome.Rejected("APK 路径必须为绝对路径：$apkPath", "BAD_PATH")
        if (!packageName.matches(Regex("[a-zA-Z0-9._]+"))) {
            return Outcome.Rejected("包名非法：$packageName", "BAD_PACKAGE")
        }
        val res = router.execute(
            ShellCommand("pm install -r -d -t $apkPath"),
            PrivilegeLevel.ROOT,
        )
        val out = res.stdout + res.stderr
        return when {
            res.isSuccess && out.contains("Success") -> Outcome.Success("降级安装完成：$packageName")
            out.contains("signatures do not match") -> Outcome.Rejected("签名不一致，拒绝降级安装", "SIGNATURE_MISMATCH")
            out.contains("INSTALL_FAILED_VERSION_DOWNGRADE") -> Outcome.Rejected("需要 -d 降级标志（已启用仍失败，可能签名校验拦截）", "VERSION_DOWNGRADE")
            else -> Outcome.Failure("降级安装失败：${res.error ?: out.take(120)}", rolledBack = false)
        }
    }
}
