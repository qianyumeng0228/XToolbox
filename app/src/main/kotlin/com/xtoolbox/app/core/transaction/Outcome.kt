package com.xtoolbox.app.core.transaction

/**
 * 执行结果五态（技术规范 §6.1-5 统一失败模型，禁止同义写法）。
 *
 * - [Success]     写入成功且回读一致；
 * - [Unverified]  写入成功但回读不一致（已按 rollback 还原）；
 * - [Unsupported] 候选路径 / 后端 / Daemon 全部不可用；
 * - [Rejected]    参数越界 / 权限不足 / 被安全策略拒绝（含原值与原因）；
 * - [Failure]     执行异常或超时（已按 rollback 还原）。
 */
sealed interface Outcome {
    val message: String

    data class Success(override val message: String = "执行成功") : Outcome
    data class Unverified(override val message: String, val rolledBack: Boolean = true) : Outcome
    data class Unsupported(override val message: String) : Outcome
    data class Rejected(override val message: String, val reason: String? = null) : Outcome
    data class Failure(override val message: String, val rolledBack: Boolean = true, val cause: Throwable? = null) : Outcome

    val isSuccess: Boolean get() = this is Success
}

/** DryRun 预览：执行前展示「将修改什么 / 原值 / 目标值 / 影响范围」 */
data class DryRunPlan(
    val action: String,
    val originalValue: String,
    val targetValue: String,
    val impact: String,
)

/** 一次写操作的上下文（审计与回滚所需） */
data class WriteContext(
    val moduleId: String,
    val action: String,
    val originalValue: String,
    val targetValue: String,
    val dangerLevel: Int, // L0-L3
)
