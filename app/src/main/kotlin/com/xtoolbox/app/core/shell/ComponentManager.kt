package com.xtoolbox.app.core.shell

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome

/**
 * 组件管理（P0-4，技术规范 §5.2 组件管理 / §3.3 组件禁用双路径）。
 *
 * 两条路径（技术规范明确）：
 *  - pm 路径：pm set-component-enabled 改包内组件状态（Shizuku，可撤销，L1/L2）；
 *  - IFW 路径：Intent Firewall 拦广播（Root，写 /data/system/ifw），P1 增强项，本模块仅探测可用性。
 *
 * 组件枚举走 PackageManager（应用侧可行），启停走 PrivilegeRouter。
 * 禁用系统应用组件风险高（L2）：UI 需二次确认；组件可恢复默认（set-component-enabled ... default）。
 */
class ComponentManager(
    private val context: Context,
    private val router: PrivilegeRouter,
) {

    /** 组件种类 */
    enum class Kind(val label: String) {
        ACTIVITY("Activity"),
        SERVICE("Service"),
        RECEIVER("Receiver"),
        PROVIDER("Provider"),
    }

    data class ComponentInfo(
        val packageName: String,
        val className: String,
        val kind: Kind,
        val enabled: Boolean,
        val hasIntentFilter: Boolean,
    ) {
        val fullName: String get() = "$packageName/$className"
    }

    /** 枚举应用全部组件（PackageManager，无需特权） */
    fun listComponents(packageName: String): List<ComponentInfo> {
        val pm = context.packageManager
        val result = mutableListOf<ComponentInfo>()
        runCatching {
            val flags = (PackageManager.GET_ACTIVITIES
                or PackageManager.GET_SERVICES
                or PackageManager.GET_RECEIVERS
                or PackageManager.GET_PROVIDERS
                or PackageManager.MATCH_DISABLED_COMPONENTS)
            val info = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
            info.activities?.forEach {
                result += ComponentInfo(packageName, it.name, Kind.ACTIVITY, it.enabled, false)
            }
            info.services?.forEach {
                result += ComponentInfo(packageName, it.name, Kind.SERVICE, it.enabled, false)
            }
            info.receivers?.forEach {
                result += ComponentInfo(packageName, it.name, Kind.RECEIVER, it.enabled, it.intentFilterOrNull() != null)
            }
            info.providers?.forEach {
                result += ComponentInfo(packageName, it.name, Kind.PROVIDER, it.enabled, false)
            }
        }
        return result.sortedBy { "${it.kind.label}_${it.className}" }
    }

    /** 组件风险标注：系统包 + Receiver 或系统关键服务 → 高风险提示 */
    fun isHighRisk(component: ComponentInfo, isSystemApp: Boolean): Boolean =
        isSystemApp && (component.kind == Kind.RECEIVER || component.kind == Kind.SERVICE)

    /**
     * 禁用组件（pm 路径）。危险等级：L1（用户应用）/ L2（系统应用）。
     * 回滚 = [enableComponent] 或 [restoreDefault]。
     */
    suspend fun disableComponent(component: ComponentInfo, isSystemApp: Boolean): Outcome {
        val res = router.execute(
            ShellCommand("pm set-component-enabled --user 0 ${component.fullName} disabled"),
            PrivilegeLevel.SHIZUKU,
        )
        return toOutcome(res, "禁用组件", if (isSystemApp) 2 else 1)
    }

    /** 启用组件（回滚用） */
    suspend fun enableComponent(component: ComponentInfo): Outcome {
        val res = router.execute(
            ShellCommand("pm set-component-enabled --user 0 ${component.fullName} enabled"),
            PrivilegeLevel.SHIZUKU,
        )
        return toOutcome(res, "启用组件", 1)
    }

    /** 恢复组件默认状态（按 manifest） */
    suspend fun restoreDefault(component: ComponentInfo): Outcome {
        val res = router.execute(
            ShellCommand("pm set-component-enabled --user 0 ${component.fullName} default"),
            PrivilegeLevel.SHIZUKU,
        )
        return toOutcome(res, "恢复组件默认", 1)
    }

    /** IFW 可用性探测（Root 增强路径；P1 起用） */
    suspend fun ifwAvailable(): Boolean {
        val res = router.execute(ShellCommand("ls -d /data/system/ifw"), PrivilegeLevel.ROOT)
        return res.isSuccess
    }

    private fun toOutcome(res: com.xtoolbox.app.core.privilege.ShellResult, action: String, level: Int): Outcome =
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
