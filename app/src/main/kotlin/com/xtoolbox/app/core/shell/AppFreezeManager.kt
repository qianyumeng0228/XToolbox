package com.xtoolbox.app.core.shell

import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult

/**
 * 应用冻结三态化（P0-3）。
 *
 * 三态强度递进（技术规范 §3.3「自启拦截三种强度」的冻结侧对应）：
 *  - [AppFreezeState.ACTIVE]      —— 正常；
 *  - [AppFreezeState.HIBERNATED]  —— 休眠：App Standby Bucket 置 restricted，可正常使用但限制后台（轻）；
 *  - [AppFreezeState.SUSPENDED]   —— 停用：pm suspend，桌面图标置灰、点击提示已停用（中）；
 *  - [AppFreezeState.FROZEN]      —— 冻结：pm disable-user，完全不可运行（重）。
 *
 * 每条写操作都带明确回滚路径（revert），全部命令走 PrivilegeRouter（Shizuku 最低档），
 * 不直接拼 shell；命令含超时由 ShellCommand 兜底。
 */
class AppFreezeManager(private val router: PrivilegeRouter) {

    enum class AppFreezeState(val label: String, val desc: String) {
        ACTIVE("正常", "无限制"),
        HIBERNATED("休眠", "限制后台，可正常使用"),
        SUSPENDED("停用", "图标置灰，点击提示已停用"),
        FROZEN("冻结", "完全禁用，无法运行"),
    }

    /** 冻结（重）：pm disable-user；回滚 = pm enable */
    suspend fun freeze(packageName: String): ShellResult =
        router.execute(ShellCommand("pm disable-user --user 0 $packageName"), PrivilegeLevel.SHIZUKU)

    /** 解冻（重回滚） */
    suspend fun unfreeze(packageName: String): ShellResult =
        router.execute(ShellCommand("pm enable --user 0 $packageName"), PrivilegeLevel.SHIZUKU)

    /** 停用（中）：pm suspend；回滚 = pm unsuspend */
    suspend fun suspend(packageName: String): ShellResult =
        router.execute(ShellCommand("pm suspend --user 0 $packageName"), PrivilegeLevel.SHIZUKU)

    /** 解除停用（中回滚） */
    suspend fun unsuspend(packageName: String): ShellResult =
        router.execute(ShellCommand("pm unsuspend --user 0 $packageName"), PrivilegeLevel.SHIZUKU)

    /** 休眠（轻）：App Standby Bucket → restricted；回滚 = active */
    suspend fun hibernate(packageName: String): ShellResult =
        router.execute(ShellCommand("am set-standby-bucket $packageName restricted"), PrivilegeLevel.SHIZUKU)

    /** 解除休眠（轻回滚） */
    suspend fun unHibernate(packageName: String): ShellResult =
        router.execute(ShellCommand("am set-standby-bucket $packageName active"), PrivilegeLevel.SHIZUKU)

    /** 批量取当前被停用（suspended）的包集合（一次 shell 调用） */
    suspend fun suspendedPackages(): Set<String> {
        val res = router.execute(ShellCommand("pm list packages --suspended"), PrivilegeLevel.SHIZUKU)
        if (!res.isSuccess) return emptySet()
        return Regex("package:(\\S+)").findAll(res.stdout).map { it.groupValues[1] }.toSet()
    }

    /** 单包 Standby Bucket（用于详情展示；探测失败返回 null） */
    suspend fun standbyBucket(packageName: String): String? {
        val res = router.execute(ShellCommand("am get-standby-bucket $packageName"), PrivilegeLevel.SHIZUKU)
        if (!res.isSuccess) return null
        return res.stdout.lineSequence().mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            .firstOrNull()?.lowercase()
    }

    /**
     * 判定单包三态。
     * @param enabled 应用 enabled 状态（由 PackageManager 提供）
     * @param suspendedSet pm list packages --suspended 的批量结果（null 表示未探测）
     * @param bucket 动态探测的 standby bucket（null 表示未探测，调用方点击详情时传入）
     */
    fun resolveState(
        enabled: Boolean,
        suspendedSet: Set<String>?,
        packageName: String,
        bucket: String? = null,
    ): AppFreezeState = when {
        !enabled -> AppFreezeState.FROZEN
        suspendedSet?.contains(packageName) == true -> AppFreezeState.SUSPENDED
        bucket != null && (bucket == "restricted" || bucket == "never") -> AppFreezeState.HIBERNATED
        else -> AppFreezeState.ACTIVE
    }
}
