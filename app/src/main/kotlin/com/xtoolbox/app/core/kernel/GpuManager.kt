package com.xtoolbox.app.core.kernel

import com.xtoolbox.app.core.device.PathCandidates
import com.xtoolbox.app.core.privilege.PrivilegeLevel
import com.xtoolbox.app.core.privilege.PrivilegeRouter
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.transaction.Outcome
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * GPU 调频（§3.1 性能调优：GPU 频率与 governor；附录 A GPU 候选路径）。
 *
 * 权限等级：ROOT（写入）。危险等级：L2（写 GPU 频率影响发热与稳定性）。
 * 候选路径按 kgsl / devfreq / mali 探测（PathCandidates），全部失败返回 Unsupported（UI 整块置灰）。
 * 回滚：写入前保存原值，写后回读不一致自动还原。
 */
class GpuManager(private val router: PrivilegeRouter) {

    data class GpuInfo(
        val present: Boolean,
        val name: String?,
        val freqKHz: Long?,
        val governor: String?,
        val loadPercent: Int?,
        val backend: String,   // kgsl / devfreq / mali / shell / unknown
    )

    fun probe(): GpuInfo {
        val freqPath = firstReadablePath(PathCandidates.gpuFreqCandidates)
        val govPath = firstReadablePath(PathCandidates.gpuGovernorCandidates)
        val loadPath = firstReadablePath(PathCandidates.gpuLoadCandidates)
        val freq = freqPath?.let { runCatching { File(it).readText().trim() }.getOrNull() }
        val gov = govPath?.let { runCatching { File(it).readText().trim() }.getOrNull() }
        val load = loadPath?.let { runCatching { File(it).readText().trim() }.getOrNull() }?.let { parseLoad(it) }
        val backend = when {
            freqPath?.contains("/kgsl/") == true || govPath?.contains("/kgsl/") == true -> "kgsl"
            freqPath?.contains("/devfreq/") == true || govPath?.contains("/devfreq/") == true -> "devfreq"
            loadPath?.contains("mali") == true -> "mali"
            freqPath != null || govPath != null -> "sysfs"
            else -> "unknown"
        }
        val present = freqPath != null || govPath != null || load != null
        return GpuInfo(
            present = present,
            name = null,
            freqKHz = freq?.toLongOrNull()?.toFreqKHz(freqPath),
            governor = gov,
            loadPercent = load,
            backend = backend,
        )
    }

    /**
     * ShizukuX shell 兜底探测：应用域直读被 SELinux / MIUI 拦截时（Android 12+ 常见），
     * 经 router 以 shell（ShizukuX 授权）执行 cat 读取 sysfs 节点，并从 SurfaceFlinger 提取 GPU 型号。
     */
    suspend fun probeWithShell(router: PrivilegeRouter): GpuInfo = withContext(Dispatchers.IO) {
        val (freqRaw, freqPath) = shellRead(router, PathCandidates.gpuFreqCandidates)
        val (govRaw, govPath) = shellRead(router, PathCandidates.gpuGovernorCandidates)
        val (loadRaw, loadPath) = shellRead(router, PathCandidates.gpuLoadCandidates)
        android.util.Log.d(
            "XToolboxGpu",
            "shell freq=[$freqRaw]@$freqPath gov=[$govRaw]@$govPath load=[$loadRaw]@$loadPath",
        )
        val freq = freqRaw?.trim()?.toLongOrNull()
        val gov = govRaw?.trim()
        val load = loadRaw?.let { parseLoad(it) }
        val name = runCatching {
            val r = router.execute(
                ShellCommand("dumpsys SurfaceFlinger 2>/dev/null | grep -m1 'GLES:'"),
                PrivilegeLevel.SHIZUKU,
            )
            if (!r.isSuccess) null
            else r.stdout.lineSequence().firstOrNull { it.contains("GLES:") }
                ?.substringAfter("GLES: ")
                ?.substringBefore("OpenGL")
                ?.trim()
                ?.substringAfterLast(", ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val matched = listOfNotNull(freqPath, govPath, loadPath)
        val backend = when {
            matched.any { it.contains("/kgsl/") } -> "kgsl"
            matched.any { it.contains("/devfreq/") } -> "devfreq"
            matched.any { it.contains("mali") } -> "mali"
            matched.isNotEmpty() -> "shell"
            else -> "unknown"
        }
        GpuInfo(
            present = freq != null || gov != null || load != null || name != null,
            name = name,
            freqKHz = freq?.toFreqKHz(freqPath),
            governor = gov,
            loadPercent = load,
            backend = backend,
        )
    }

    private suspend fun shellRead(router: PrivilegeRouter, candidates: List<String>): Pair<String?, String?> {
        for (c in candidates) {
            val r = router.execute(
                ShellCommand("cat $c 2>/dev/null"),
                PrivilegeLevel.SHIZUKU,
            )
            android.util.Log.d("XToolboxGpu", "exec [$c] -> ok=${r.isSuccess} code=${r.exitCode} out=[${r.stdout.trim().take(40)}] err=[${r.error}]")
            if (r.isSuccess) {
                val v = r.stdout.trim()
                if (v.isNotBlank()) return v to c
            }
        }
        return null to null
    }

    /** 写 GPU 频率（L2；回滚 = 原值） */
    suspend fun writeFrequency(hzKHz: Long): Outcome {
        val path = firstReadablePath(PathCandidates.gpuFreqCandidates)
            ?: return Outcome.Unsupported("无 GPU 频率节点（本机不支持或需 Root）")
        val backup = runCatching { File(path).readText().trim().toLong() }.getOrNull()
            ?: return Outcome.Unsupported("读取当前频率失败")
        val res = router.execute(
            ShellCommand("echo $hzKHz > $path"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        val now = runCatching { File(path).readText().trim().toLong() }.getOrNull()
        return if (now == hzKHz) {
            Outcome.Success("GPU 频率已设为 ${hzKHz / 1000} MHz")
        } else {
            File(path).writeTextSafe(backup.toString())
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 写 GPU governor（L2；回滚 = 原值） */
    suspend fun writeGovernor(governor: String): Outcome {
        val path = firstReadablePath(PathCandidates.gpuGovernorCandidates)
            ?: return Outcome.Unsupported("无 GPU governor 节点")
        val backup = runCatching { File(path).readText().trim() }.getOrNull() ?: ""
        val res = router.execute(
            ShellCommand("echo $governor > $path"),
            PrivilegeLevel.ROOT,
        )
        if (!res.isSuccess) return Outcome.Failure("写入失败：${res.error}", rolledBack = true)
        return if (runCatching { File(path).readText().trim() }.getOrNull() == governor) {
            Outcome.Success("GPU governor 已设为 $governor")
        } else {
            File(path).writeTextSafe(backup)
            Outcome.Unverified("回读不一致（已还原 $backup）", rolledBack = true)
        }
    }

    /** 恢复默认（运行时参数，重启还原） */
    suspend fun restore(): Outcome =
        Outcome.Success("GPU 调频为运行时参数，重启后自动恢复系统默认")

    private fun firstReadablePath(candidates: List<String>): String? {
        for (c in candidates) {
            val f = File(c)
            if (f.exists()) {
                val v = runCatching { f.readText().trim() }.getOrNull()
                if (!v.isNullOrBlank()) return c
            }
        }
        return null
    }

    private fun parseLoad(raw: String): Int? {
        // kgsl gpubusy: "busy_time idle_time"；gpu_busy_percentage: 数字（百分比）；devfreq load: "x@freq"；mali: 数字
        val parts = raw.trim().split(Regex("\\s+"))
        return when {
            parts.size >= 2 -> {
                val busy = parts[0].toLongOrNull() ?: return null
                val idle = parts[1].toLongOrNull() ?: return null
                if (busy + idle > 0) ((busy * 100) / (busy + idle)).toInt() else 0
            }
            raw.contains("@") -> raw.substringBefore('@').toIntOrNull()
            else -> raw.toIntOrNull()?.coerceIn(0, 100)
        }
    }
}

/** gpuclk（kgsl）单位为 Hz，devfreq cur_freq 单位为 kHz；统一转 kHz */
private fun Long?.toFreqKHz(path: String?): Long? {
    if (this == null) return null
    return if (path?.contains("/kgsl/") == true) this / 1000 else this
}

private fun String.toLongOrNull(): Long? = runCatching { toLong() }.getOrNull()

private fun File.writeTextSafe(s: String) {
    runCatching { writeText(s) }
}
