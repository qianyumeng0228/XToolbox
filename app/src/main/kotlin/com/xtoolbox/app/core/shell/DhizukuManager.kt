package com.xtoolbox.app.core.shell

import com.xtoolbox.app.core.transaction.Outcome

/**
 * Dhizuku 借权深化（P2-1，技术规范 §4.1 ShizukuX 增强 API）。
 *
 * ShizukuX 将 shell 权限与设备所有者（Dhizuku 同款）能力集于一身：
 * 激活 DO 后应用可执行 DeviceOwner 级操作（静默安装 / 应用隐藏 / 跨用户 / 读 IMEI）。
 * 权限等级：DEVICE_OWNER（借权）；危险等级：L1（借权本身只读探测）。
 * 仅接受 ShizukuX 服务端（[ShizukuXAuth]），原版 Shizuku / 魔改分支 / 独立 Dhizuku 一律拒绝。
 * 不可用时如实降级并给出原因（UI「查看原因」）。
 */
class DhizukuManager(private val shizukuClient: ShizukuClient) {

    data class DhizukuState(
        val shizukuReady: Boolean,
        val dhizukuAvailable: Boolean,
        val deviceOwnerActive: Boolean,
    )

    /** 探测 ShizukuX 设备所有者能力（只读，L0）；shizukuReady 已含 ShizukuX 专属鉴权 */
    suspend fun probe(): DhizukuState {
        val shizukuReady = shizukuClient.isReady()
        val dhizuku = runCatching {
            shizukuReady && rikka.shizuku.ShizukuXAPI.Dhizuku.isAvailable()
        }.getOrDefault(false)
        val doActive = dhizuku && runCatching {
            rikka.shizuku.ShizukuXAPI.Dhizuku.getBinder() != null
        }.getOrDefault(false)
        return DhizukuState(shizukuReady, dhizuku, doActive)
    }

    /** 借权状态到 Outcome（供 UI 统一呈现） */
    suspend fun capabilityOutcome(): Outcome {
        val s = probe()
        return when {
            s.deviceOwnerActive -> Outcome.Success("ShizukuX 设备所有者借权已激活")
            s.dhizukuAvailable -> Outcome.Unsupported("ShizukuX 已授权，但设备所有者未激活（请在 ShizukuX 中激活 DO）")
            s.shizukuReady -> Outcome.Unsupported("ShizukuX 已授权，但 DO Binder 不可用")
            else -> Outcome.Rejected("仅接受 ShizukuX 服务端：未授权或服务端非 ShizukuX", "NO_SHIZUKUX")
        }
    }
}
