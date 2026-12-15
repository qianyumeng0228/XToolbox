package com.xtoolbox.app.core.shell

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
 * 交互式 shell 会话（rish 等价实现）。
 *
 * 基于 ShizukuRemoteProcess 保持 `sh` 长会话：stdout/stderr 持续汇入输出流，
 * 通过 send() 写 stdin 执行命令。输出按行累积，最多保留 [MAX_LINES] 行。
 * 会话结束后 [closed] 置 true。
 */
class TerminalSession(private val process: ShizukuRemoteProcess) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _output = MutableStateFlow<String>("")
    val output: StateFlow<String> = _output

    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed

    private var readerJob: Job? = null

    /** 会话就绪（进程已启动，可输入命令） */
    val ready: Boolean get() = !_closed.value

    init {
        readerJob = scope.launch {
            val out = StringBuilder()
            val outReader = process.inputStream.bufferedReader()
            val errReader = process.errorStream.bufferedReader()
            // 先打印一个小横幅，确认会话已建立
            _output.value = "X 工具箱 · ShizukuX shell 会话已建立（UID 2000，shell 身份）\n"
            try {
                // 轮询合并两个流（避免阻塞在单个 readLine 上）
                while (isActive) {
                    val line = pollLine(outReader)
                    val errLine = if (line == null) pollLine(errReader) else null
                    if (line != null) {
                        appendLine(out, line)
                    } else if (errLine != null) {
                        appendLine(out, errLine)
                    }
                    if (!process.alive()) break
                    if (line == null && errLine == null) Thread.sleep(40)
                }
            } catch (_: IOException) {
                // 会话被销毁
            } catch (_: Throwable) {
                // ignore
            }
            appendLine(out, "\n[会话已结束]")
            _output.value = trimToMax(out.toString())
            _closed.value = true
        }
    }

    private fun appendLine(sb: StringBuilder, line: String) {
        sb.append(line).append('\n')
        // 输出增长时同步状态（控制在 200ms 内至多刷新一次由调用方节流，这里直接更新）
        _output.value = trimToMax(sb.toString())
    }

    private fun pollLine(reader: BufferedReader): String? = try {
        if (reader.ready()) reader.readLine() else null
    } catch (_: IOException) {
        null
    }

    private fun trimToMax(s: String): String {
        val lines = s.split('\n')
        if (lines.size <= MAX_LINES) return s
        return lines.takeLast(MAX_LINES).joinToString("\n")
    }

    /** 发送一条命令（以换行结尾） */
    fun send(command: String) {
        if (_closed.value) return
        try {
            process.outputStream.write((command + "\n").toByteArray(Charsets.UTF_8))
            process.outputStream.flush()
        } catch (_: IOException) {
            // 写失败视为会话结束
        }
    }

    /** 终止会话并释放资源 */
    fun close() {
        readerJob?.cancel()
        try {
            process.destroy()
        } catch (_: Throwable) {
        }
        scope.cancel()
        _closed.value = true
    }

    companion object {
        const val MAX_LINES = 500
    }
}
