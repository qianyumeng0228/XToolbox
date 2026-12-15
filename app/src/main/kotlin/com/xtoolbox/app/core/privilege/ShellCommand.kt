package com.xtoolbox.app.core.privilege

/**
 * 一条待执行的 shell 命令（统一由 sh -c 包裹执行，跨执行器保持一致）。
 */
data class ShellCommand(
    val raw: String,
    val timeoutMs: Long = 15_000L,
)

/**
 * shell 执行结果：stdout / stderr / 退出码 / 实际执行档位 / 错误信息。
 */
data class ShellResult(
    val stdout: String = "",
    val stderr: String = "",
    val exitCode: Int = -1,
    val privilege: PrivilegeLevel = PrivilegeLevel.NORMAL,
    val error: String? = null,
) {
    val isSuccess: Boolean get() = exitCode == 0 && error == null

    companion object {
        /** 权限不足（router 检测后返回） */
        fun insufficient(needed: PrivilegeLevel, current: PrivilegeLevel): ShellResult =
            ShellResult(
                exitCode = EXIT_INSUFFICIENT,
                error = "该操作需要 ${needed.label} 及以上权限，当前为 ${current.label}",
                privilege = current,
            )

        /** 当前档位不支持 shell 操作（NORMAL 执行器占位） */
        fun unsupported(current: PrivilegeLevel): ShellResult =
            ShellResult(
                exitCode = EXIT_UNSUPPORTED,
                error = "当前模式（${current.label}）不支持 shell 操作",
                privilege = current,
            )

        const val EXIT_INSUFFICIENT = -5
        const val EXIT_UNSUPPORTED = -2
    }
}
