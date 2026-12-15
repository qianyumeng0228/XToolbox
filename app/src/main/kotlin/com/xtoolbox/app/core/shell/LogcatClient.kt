package com.xtoolbox.app.core.shell

import android.content.Context
import android.content.Intent
import com.xtoolbox.app.core.privilege.ShellCommand
import com.xtoolbox.app.core.privilege.ShellResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import rikka.shizuku.ShizukuRemoteProcess
import java.io.BufferedReader
import java.io.IOException

/**
 * Logcat 采集客户端（P0-2 日志 / 崩溃 / ANR）。
 *
 * 权限要求：L0 只读，最低 Shizuku（shell 身份）。普通应用无权读取系统日志，
 * 未授权时 [canRead] 返回 false，UI 层展示升级引导（不得静默失败）。
 *
 * 能力分层：
 *  - [start] / [stop]：实时流（logcat -v threadtime），客户端按级别/关键字/缓冲区过滤；
 *  - [crashHistory]：crash 缓冲区一次快照，解析 FATAL EXCEPTION 崩溃块；
 *  - [anrHistory]：dumpsys dropbox 快照，解析 data_app_anr / system_app_anr 条目；
 *  - 导出：全文经 Intent 分享（无文件写入权限要求，避免 FileProvider 复杂度）。
 */
class LogcatClient(
    private val context: Context,
    private val shizukuClient: ShizukuClient,
) {

    /** 单条日志行（threadtime 格式解析结果） */
    data class LogLine(
        val time: String?,
        val pid: String?,
        val tid: String?,
        val level: Char?,
        val tag: String?,
        val message: String,
        val raw: String,
    ) {
        val levelLabel: String get() = level?.toString() ?: "?"
    }

    /** 崩溃条目（Java 崩溃块） */
    data class CrashEntry(
        val time: String,
        val process: String?,
        val exception: String?,
        val stackLines: List<String>,
    ) {
        val summary: String
            get() = process?.let { "$it · " }?.plus(exception ?: "未知异常") ?: (exception ?: "未知异常")
    }

    /** ANR 条目（dropbox 解析） */
    data class AnrEntry(
        val time: String,
        val tag: String,
        val packageName: String?,
        val detailLines: List<String>,
    ) {
        val summary: String get() = packageName ?: tag
    }

    data class History(val crashes: List<CrashEntry>, val anrs: List<AnrEntry>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var process: ShizukuRemoteProcess? = null
    private var readerJob: Job? = null

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _lines = MutableStateFlow<List<LogLine>>(emptyList())
    val lines: StateFlow<List<LogLine>> = _lines

    /** 能否读取（Shizuku 已授权） */
    fun canRead(): Boolean = shizukuClient.isReady()

    /**
     * 启动实时 logcat 流。
     * @param buffer  缓冲区：main / system / crash / events
     * @param minLevel 最低级别：V/D/I/W/E/F
     * @param keyword 关键字（null/空=不过滤，匹配 message 与 tag，忽略大小写）
     */
    fun start(buffer: String, minLevel: Char, keyword: String? = null) {
        if (_running.value) return
        if (!canRead()) {
            _running.value = false
            return
        }
        val k = keyword?.trim().orEmpty().lowercase()
        val proc = try {
            shizukuClient.openProcess(
                arrayOf("logcat", "-v", "threadtime", "-b", buffer, "*:$minLevel"),
            )
        } catch (_: Throwable) {
            null
        }
        if (proc == null) {
            _running.value = false
            return
        }
        process = proc
        _running.value = true

        readerJob = scope.launch {
            val reader = proc.inputStream.bufferedReader()
            val pending = mutableListOf<LogLine>()
            try {
                while (isActive) {
                    val line = pollLine(reader) ?: break
                    val parsed = parseLine(line) ?: continue
                    if (k.isNotEmpty() && !parsed.tag.orEmpty().lowercase().contains(k) &&
                        !parsed.message.lowercase().contains(k)
                    ) {
                        continue
                    }
                    pending.add(parsed)
                    if (pending.size >= FLUSH_BATCH) {
                        _lines.value = (_lines.value + pending).takeLast(MAX_LINES)
                        pending.clear()
                    }
                }
            } catch (_: IOException) {
                // 进程退出视为流结束
            } catch (_: Throwable) {
                // 读取异常按流结束处理
            }
            if (pending.isNotEmpty()) {
                _lines.value = (_lines.value + pending).takeLast(MAX_LINES)
            }
            _running.value = false
            process = null
        }
    }

    /** 停止实时流并销毁进程 */
    fun stop() {
        readerJob?.cancel()
        try {
            process?.destroy()
        } catch (_: Throwable) {
        }
        process = null
        _running.value = false
    }

    /** 清空已采集的行 */
    fun clear() {
        _lines.value = emptyList()
    }

    /**
     * 崩溃 / ANR 历史快照。
     * - crashes：crash 缓冲区（logcat -b crash -d），解析 FATAL EXCEPTION 块；
     * - anrs：dumpsys dropbox（ShellCommand 带超时），解析 ANR 条目。
     * 任一路径失败不影响另一路（部分失败降级，UI 展示原因）。
     */
    suspend fun history(): History {
        val crashText = shizukuClient.exec(ShellCommand("logcat -b crash -d -v threadtime", TIMEOUT_MS))
        val crashes = if (crashText.isSuccess) parseCrashes(crashText.stdout) else emptyList()

        val dropbox = shizukuClient.exec(ShellCommand("dumpsys dropbox --print", TIMEOUT_MS))
        val anrs = if (dropbox.isSuccess) parseAnrs(dropbox.stdout) else emptyList()

        return History(crashes, anrs)
    }

    /** 导出：将全文经系统分享面板发出（复制 + 分享两种出口由 UI 层提供） */
    fun shareAll() {
        val text = _lines.value.joinToString("\n") { it.raw }
        if (text.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, "X工具箱 Logcat 导出")
        }
        context.startActivity(Intent.createChooser(intent, "导出 Logcat 日志"))
    }

    fun release() {
        stop()
        scope.cancel()
    }

    // ============ 解析 ============

    /** threadtime 行：`09-15 07:00:00.123  1234  5678 I Tag     : msg` */
    private fun parseLine(line: String): LogLine? {
        val m = THREADTIME_RE.find(line) ?: return LogLine(null, null, null, null, null, line, line)
        return LogLine(
            time = m.groupValues[1],
            pid = m.groupValues[2],
            tid = m.groupValues[3],
            level = m.groupValues[4].firstOrNull(),
            tag = m.groupValues[5].trim(),
            message = m.groupValues[6],
            raw = line,
        )
    }

    private fun parseCrashes(text: String): List<CrashEntry> {
        val result = mutableListOf<CrashEntry>()
        val lines = text.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (!line.contains("FATAL EXCEPTION")) {
                i++
                continue
            }
            val block = mutableListOf(line)
            var j = i + 1
            var process: String? = null
            var exception: String? = null
            val stack = mutableListOf<String>()
            while (j < lines.size && !lines[j].contains("FATAL EXCEPTION")) {
                val l = lines[j]
                block.add(l)
                val pm = Regex("Process:\\s*([\\w.]+)").find(l)
                if (pm != null) process = pm.groupValues[1]
                val em = Regex("^\\s*([\\w.$]+(?:Exception|Error)(?:[^:]|$))").find(l.trimStart())
                if (em != null && exception == null) exception = em.groupValues[1].trim()
                if (l.trimStart().startsWith("at ") || l.contains("at ")) stack.add(l.trim())
                j++
            }
            result.add(CrashEntry(
                time = parseCrashTime(lines.getOrNull(i - 1)?.let { it }) ?: "",
                process = process,
                exception = exception,
                stackLines = stack.take(20),
            ))
            i = j
        }
        return result
    }

    /** 崩溃块前一行通常是时间戳行（threadtime），尽力提取 */
    private fun parseCrashTime(prevLine: String?): String? {
        if (prevLine == null) return null
        val m = THREADTIME_RE.find(prevLine) ?: return null
        return m.groupValues[1]
    }

    private fun parseAnrs(text: String): List<AnrEntry> {
        val result = mutableListOf<AnrEntry>()
        // dropbox 条目头：`2026-09-15 07:00:00 (+11m 00s) 0 data_app_anr (application not responding)`
        val entryRe = Regex("^(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})\\s+\\([^)]*\\)\\s+\\d+\\s+(system_app_anr|data_app_anr)")
        val lines = text.lines()
        var i = 0
        while (i < lines.size) {
            val m = entryRe.find(lines[i])
            if (m == null) {
                i++
                continue
            }
            val tag = m.groupValues[2]
            val time = m.groupValues[1]
            val detail = mutableListOf<String>()
            var j = i + 1
            while (j < lines.size) {
                if (entryRe.containsMatchIn(lines[j])) break
                if (lines[j].startsWith("  ") || lines[j].startsWith("\t")) detail.add(lines[j].trim())
                j++
            }
            result.add(
                AnrEntry(
                    time = time,
                    tag = tag,
                    packageName = detail.firstOrNull { it.contains("/") }?.substringBefore(":")?.substringBefore(" ")
                        ?: detail.firstOrNull(),
                    detailLines = detail.take(12),
                )
            )
            i = j
        }
        return result.takeLast(30)
    }

    private fun pollLine(reader: BufferedReader): String? = try {
        reader.readLine()
    } catch (_: IOException) {
        null
    }

    companion object {
        private val THREADTIME_RE = Regex(
            "^(\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+(\\d+)\\s+(\\d+)\\s+([VDIWEF])\\s+([^:]+):\\s?(.*)$"
        )
        private const val MAX_LINES = 2000
        private const val FLUSH_BATCH = 40
        private const val TIMEOUT_MS = 20_000L
    }
}
