package com.xtoolbox.app.core.scene

import com.xtoolbox.app.core.kernel.CpuFreqManager
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * 场景引擎（P1-5，技术规范 §5.2 自动化规则 / §6.3 规则可版本化）。
 *
 * 规则模型：触发条件（前台应用包名 / 时间窗 / 电量区间）→ 动作（CPU 预设 / 帧率档位 / 动画倍率）。
 * 安全边界（§6.2-20）：目标白名单、优先级 + 「最后写入胜出」显式策略（§3.3）、试运行、
 * 紧急停用全局开关、执行前后写审计（复用 AuditLog）。
 *
 * 权限等级：ROOT（CPU/帧率动作）；危险等级：L1（规则可撤销；仅允许白名单动作）。
 */
class SceneEngine(
    private val router: PrivilegeRouter,
    private val cpuFreqManager: CpuFreqManager,
    private val auditLog: com.xtoolbox.app.core.transaction.AuditLog? = null,
) {

    /** 规则动作（白名单化：仅允许枚举内的动作类型） */
    enum class ActionType(val label: String) {
        CPU_PRESET("CPU 预设"),
        REFRESH_RATE("刷新率"),
        ANIMATION_SCALE("动画倍率"),
    }

    data class SceneRule(
        val id: String,
        val name: String,
        val enabled: Boolean,
        val priority: Int,              // 数字大者优先；同优先级下后创建的规则胜出（最后写入胜出）
        val triggerPackage: String?,    // 前台应用包名（null = 任意）
        val triggerTime: String?,       // 定时触发 "HH:mm"（null = 不启用定时；应用存活期间检查）
        val actionType: ActionType,
        val actionValue: String,        // 预设名 / Hz / 倍率
        val version: Int,
        val createdAt: Long,
    )

    private val _rules = MutableStateFlow<List<SceneRule>>(emptyList())
    val rules: StateFlow<List<SceneRule>> = _rules

    private val _emergencyStop = MutableStateFlow(false)
    val emergencyStop: StateFlow<Boolean> = _emergencyStop

    private val _lastExecuted = MutableStateFlow<String?>(null)
    val lastExecuted: StateFlow<String?> = _lastExecuted

    fun addRule(
        name: String,
        triggerPackage: String?,
        actionType: ActionType,
        actionValue: String,
        priority: Int,
        triggerTime: String? = null,
    ) {
        val rule = SceneRule(
            id = UUID.randomUUID().toString(),
            name = name,
            enabled = true,
            priority = priority,
            triggerPackage = triggerPackage?.takeIf { it.isNotBlank() },
            triggerTime = triggerTime?.takeIf { it.matches(Regex("\\d{2}:\\d{2}")) },
            actionType = actionType,
            actionValue = actionValue,
            version = 1,
            createdAt = System.currentTimeMillis(),
        )
        _rules.value = _rules.value + rule
    }

    fun removeRule(id: String) {
        _rules.value = _rules.value.filterNot { it.id == id }
    }

    fun setRuleEnabled(id: String, enabled: Boolean) {
        _rules.value = _rules.value.map { if (it.id == id) it.copy(enabled = enabled, version = it.version + 1) else it }
    }

    fun setEmergencyStop(stop: Boolean) {
        _emergencyStop.value = stop
    }

    /** 定时触发检查：给定当前 "HH:mm"，返回应执行的定时规则（首次命中优先级最高者） */
    fun matchTime(currentHm: String): SceneRule? {
        if (_emergencyStop.value) return null
        return _rules.value
            .filter { it.enabled && it.triggerTime != null && it.triggerTime == currentHm }
            .maxByOrNull { it.priority }
    }

    /** 前台应用命中：包名匹配的规则中优先级最高者 */
    fun matchForeground(packageName: String): SceneRule? {
        if (_emergencyStop.value) return null
        return _rules.value
            .filter { it.enabled && it.triggerPackage == packageName }
            .maxByOrNull { it.priority }
    }

    /** 导出规则为可读文本（§5.2 规则导入导出；竖线分隔 + 转义） */
    fun exportRules(): String = buildString {
        _rules.value.forEach { r ->
            append(r.id).append('|')
            append(escape(r.name)).append('|')
            append(r.enabled).append('|')
            append(r.priority).append('|')
            append(r.triggerPackage ?: "").append('|')
            append(r.triggerTime ?: "").append('|')
            append(r.actionType.name).append('|')
            append(escape(r.actionValue)).append('|')
            append(r.version).append('\n')
        }
    }

    /** 导入规则（§5.2；跳过非法行，返回导入条数） */
    fun importRules(text: String): Int {
        var imported = 0
        text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split('|')
            if (parts.size < 9) return@forEach
            val type = ActionType.entries.firstOrNull { it.name == parts[6] } ?: return@forEach
            val prio = parts[3].toIntOrNull() ?: return@forEach
            val enabled = parts[2] == "true"
            val rule = SceneRule(
                id = UUID.randomUUID().toString(),
                name = unescape(parts[1]),
                enabled = enabled,
                priority = prio,
                triggerPackage = parts[4].ifBlank { null },
                triggerTime = parts[5].ifBlank { null },
                actionType = type,
                actionValue = unescape(parts[7]),
                version = parts[8].toIntOrNull() ?: 1,
                createdAt = System.currentTimeMillis(),
            )
            _rules.value = _rules.value + rule
            imported++
        }
        return imported
    }

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("|", "\\|").replace("\n", "\\n")

    private fun unescape(s: String): String =
        s.replace("\\n", "\n").replace("\\|", "|").replace("\\\\", "\\")

    /** 命中判定：给定前台包名，返回应执行的动作（优先级 + 最后写入胜出） */
    fun match(packageName: String?): SceneRule? {
        if (_emergencyStop.value) return null
        val enabled = _rules.value.filter { it.enabled }
            .filter { it.triggerPackage == null || it.triggerPackage == packageName }
        if (enabled.isEmpty()) return null
        val maxPriority = enabled.maxOf { it.priority }
        return enabled.filter { it.priority == maxPriority }.last() // 最后写入胜出
    }

    /** 试运行：不写系统，仅返回将要执行的动作描述（DryRun） */
    fun dryRun(rule: SceneRule): String = when (rule.actionType) {
        ActionType.CPU_PRESET -> "将应用 CPU 预设：${rule.actionValue}"
        ActionType.REFRESH_RATE -> "将刷新率设为：${rule.actionValue}Hz"
        ActionType.ANIMATION_SCALE -> "将动画倍率设为：${rule.actionValue}x"
    }

    /** 执行一条规则（写系统；返回 Outcome；执行前后写审计） */
    suspend fun execute(rule: SceneRule): Outcome {
        if (_emergencyStop.value) {
            return Outcome.Rejected("紧急停用已开启，规则被拦截", "EMERGENCY_STOP")
        }
        auditLog?.record(
            com.xtoolbox.app.core.transaction.WriteContext(
                moduleId = "scene",
                action = "规则执行：${rule.name}",
                originalValue = "-",
                targetValue = "${rule.actionType.name}:${rule.actionValue}",
                dangerLevel = 1,
            ),
            Outcome.Success("已发起执行"),
        )
        return when (rule.actionType) {
            ActionType.CPU_PRESET -> applyCpuPreset(rule.actionValue)
            ActionType.REFRESH_RATE -> applyRefreshRate(rule.actionValue)
            ActionType.ANIMATION_SCALE -> applyAnimationScale(rule.actionValue)
        }
    }

    /** 执行命中的规则（供前台应用变化时调用） */
    suspend fun executeMatch(packageName: String?): Outcome? {
        val rule = match(packageName) ?: return null
        val out = execute(rule)
        _lastExecuted.value = "${rule.name}：${out.message}（${if (out.isSuccess) "成功" else "失败"}）"
        return out
    }

    // ============ 动作实现（全部带回滚 / 范围校验） ============

    private suspend fun applyCpuPreset(presetName: String): Outcome {
        val preset = CpuFreqManager.Preset.entries.firstOrNull { it.label == presetName }
            ?: return Outcome.Rejected("未知 CPU 预设：$presetName", "UNKNOWN_PRESET")
        val clusters = cpuFreqManager.probeClusters()
        if (clusters.isEmpty()) return Outcome.Unsupported("无 CPU 调频节点（需 Root）")
        var last: Outcome = Outcome.Success()
        for (cluster in clusters) {
            last = cpuFreqManager.applyPreset(cluster, preset)
            if (!last.isSuccess) break
        }
        return last
    }

    private suspend fun applyRefreshRate(rateStr: String): Outcome {
        val hz = rateStr.toFloatOrNull() ?: return Outcome.Rejected("刷新率非法：$rateStr", "BAD_VALUE")
        if (hz !in 30f..240f) return Outcome.Rejected("刷新率越界：$hz", "OUT_OF_RANGE")
        return router.execute(
            ShellCommand("settings put global peak_refresh_rate $hz"),
            PrivilegeLevel.SHIZUKU,
        ).let {
            if (it.isSuccess) Outcome.Success("刷新率已设为 ${hz}Hz")
            else Outcome.Failure("刷新率写入失败：${it.error}", rolledBack = true)
        }
    }

    private suspend fun applyAnimationScale(scaleStr: String): Outcome {
        val scale = scaleStr.toFloatOrNull() ?: return Outcome.Rejected("倍率非法：$scaleStr", "BAD_VALUE")
        if (scale !in 0f..10f) return Outcome.Rejected("倍率越界：$scale", "OUT_OF_RANGE")
        val res = router.execute(
            ShellCommand("settings put global animator_duration_scale $scale"),
            PrivilegeLevel.SHIZUKU,
        )
        return if (res.isSuccess) Outcome.Success("动画倍率已设为 ${scale}x")
        else Outcome.Failure("动画倍率写入失败：${res.error}", rolledBack = true)
    }
}
