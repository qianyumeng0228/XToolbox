package com.xtoolbox.app.core.shell

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 自启分级管理（P0-5，技术规范 §3.3「自启拦截三种强度」）。
 *
 * 三种强度（递进）：
 *  - [Strength.BLOCK_BOOT]   强度1 禁止后台启动：禁用自启广播接收器（boot 等隐式广播）+ RUN_IN_BACKGROUND deny；
 *  - [Strength.LIMIT_BG]     强度2 限制后台执行：App Standby Bucket → restricted；
 *  - [Strength.BLOCK_NET]   强度3 阻止通知与网络：POST_NOTIFICATION / INTERNET AppOps deny。
 *
 * 全部命令走 PrivilegeRouter（Shizuku）；每项带独立回滚。危险等级 L1（可撤销，普通确认）。
 */
class AutoStartManager(
    private val context: Context,
    private val router: PrivilegeRouter,
) {

    enum class Strength(val label: String, val desc: String) {
        BLOCK_BOOT("禁止后台启动", "禁用自启广播接收器 + 限制后台运行"),
        LIMIT_BG("限制后台执行", "Standby Bucket → restricted"),
        BLOCK_NET("阻止通知与网络", "禁用通知权限 + 网络访问"),
    }

    /** 自启接收器（带 BOOT_COMPLETED 等隐式广播的 receiver） */
    data class BootReceiver(
        val packageName: String,
        val className: String,
        val action: String,
        val enabled: Boolean,
    )

    /** 枚举应用的自启接收器（PackageManager，无需特权） */
    fun listBootReceivers(packageName: String): List<BootReceiver> {
        val pm = context.packageManager
        val bootActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.LOCKED_BOOT_COMPLETED",
            "android.intent.action.MEDIA_MOUNTED",
            "android.intent.action.PACKAGE_ADDED",
            "android.net.conn.CONNECTIVITY_CHANGE",
        )
        val result = mutableListOf<BootReceiver>()
        runCatching {
            val flags = PackageManager.GET_RECEIVERS or PackageManager.MATCH_DISABLED_COMPONENTS
            val info = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
            info.receivers?.forEach { ri ->
                val actions = mutableListOf<String>()
                val f = ri.intentFilterOrNull()
                if (f != null) {
                    val iter = f.actionsIterator()
                    while (iter.hasNext()) {
                        actions.add(iter.next())
                    }
                }
                actions.filter { bootActions.contains(it) }.distinct().forEach { action ->
                    result += BootReceiver(packageName, ri.name, action, ri.enabled)
                }
            }
        }
        return result
    }

    /** 禁用单个自启接收器（回滚 = [enableReceiver]） */
    suspend fun disableReceiver(receiver: BootReceiver): Outcome {
        val res = router.execute(
            ShellCommand("pm set-component-enabled --user 0 ${receiver.packageName}/${receiver.className} disabled"),
            PrivilegeLevel.SHIZUKU,
        )
        return toOutcome(res, "禁用接收器 ${receiver.className.substringAfterLast('.')}")
    }

    suspend fun enableReceiver(receiver: BootReceiver): Outcome {
        val res = router.execute(
            ShellCommand("pm set-component-enabled --user 0 ${receiver.packageName}/${receiver.className} enabled"),
            PrivilegeLevel.SHIZUKU,
        )
        return toOutcome(res, "启用接收器 ${receiver.className.substringAfterLast('.')}")
    }

    /** 强度2：限制后台执行（回滚 = active） */
    suspend fun limitBackground(packageName: String, enable: Boolean): Outcome {
        val bucket = if (enable) "restricted" else "active"
        val res = router.execute(
            ShellCommand("am set-standby-bucket $packageName $bucket"),
            PrivilegeLevel.SHIZUKU,
        )
        return toOutcome(res, if (enable) "限制后台执行" else "恢复后台执行")
    }

    /** 强度3：阻止通知与网络（AppOps；回滚 = allow） */
    suspend fun blockNotificationAndNet(packageName: String, enable: Boolean): Outcome {
        val mode = if (enable) "deny" else "allow"
        val ops = listOf("POST_NOTIFICATION", "INTERNET")
        var last: Outcome = Outcome.Success()
        for (op in ops) {
            val res = router.execute(
                ShellCommand("appops set $packageName $op $mode"),
                PrivilegeLevel.SHIZUKU,
            )
            last = toOutcome(res, "$op $mode")
            if (!last.isSuccess) break
        }
        return last
    }

    private fun toOutcome(res: com.xtoolbox.app.core.privilege.ShellResult, action: String): Outcome =
        when {
            res.isSuccess -> Outcome.Success("${action}成功")
            res.exitCode == com.xtoolbox.app.core.privilege.ShellResult.EXIT_INSUFFICIENT ->
                Outcome.Rejected("${action}：权限不足（需 ShizukuX）", "EXIT_INSUFFICIENT")
            res.exitCode == com.xtoolbox.app.core.privilege.ShellResult.EXIT_UNSUPPORTED ->
                Outcome.Unsupported("${action}：当前后端不支持")
            else -> Outcome.Failure("${action}失败：${res.error ?: res.stderr.take(120)}", rolledBack = false)
        }
}

/** 反射读取 ReceiverInfo 的 IntentFilter（静态类型为 ActivityInfo，intent 字段不可见） */
private fun android.content.pm.ActivityInfo.intentFilterOrNull(): android.content.IntentFilter? = try {
    this.javaClass.getField("intent").get(this) as? android.content.IntentFilter
} catch (_: Throwable) {
    null
}
