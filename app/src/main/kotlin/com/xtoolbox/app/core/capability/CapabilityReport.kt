package com.xtoolbox.app.core.capability

import com.xtoolbox.app.core.privilege.PrivilegeLevel

/**
 * 能力探测结果三态（技术规范 §6.7 限定词，禁止同义写法）。
 *
 * - SUPPORTED   ：当前设备完整支持，可直接使用；
 * - PARTIAL     ：部分支持（如缺少更高权限、后端 Daemon 缺失，可降级使用）；
 * - UNSUPPORTED ：当前设备/版本不支持（如厂商未暴露、Android 版本限制）。
 *
 * UI 依据 status 渲染能力徽章（CapabilityBadge），并必须提供「查看原因」入口。
 */
enum class CapabilityStatus {
    SUPPORTED,
    PARTIAL,
    UNSUPPORTED,
}

/**
 * 单项能力检查明细：能力报告的原子粒度。
 * UI 展开「查看原因」时逐条展示，避免「只置灰不解释」。
 */
data class CapabilityCheck(
    val name: String,
    val passed: Boolean,
    val message: String,
)

/**
 * 一份完整的能力探测报告（技术规范 CapabilityReport）。
 *
 * @param capabilityId 能力唯一标识（如 "app_ops_write"），用于 UI 稳定 key 与审计日志
 * @param title        面向用户的能力名
 * @param status       三态结论
 * @param reason       一句话原因（SUPPORTED 时说明依赖项，PARTIAL/UNSUPPORTED 时说明缺口）
 * @param checks       检查明细（原子粒度，供「查看原因」展开）
 * @param minPrivilege 该能力最低所需权限档位（PrivilegeLevel）
 * @param dangerLevel  危险等级 L0 只读 / L1 可撤销 / L2 二次确认 / L3 高风险（技术规范 §6.1）
 */
data class CapabilityReport(
    val capabilityId: String,
    val title: String,
    val status: CapabilityStatus,
    val reason: String,
    val checks: List<CapabilityCheck>,
    val minPrivilege: PrivilegeLevel,
    val dangerLevel: Int = 0,
)
