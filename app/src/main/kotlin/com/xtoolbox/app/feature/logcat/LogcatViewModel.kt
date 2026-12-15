package com.xtoolbox.app.feature.logcat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xtoolbox.app.XToolboxApp
import com.xtoolbox.app.core.shell.LogcatClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 日志 / 崩溃 / ANR 页 ViewModel（P0-2）。
 * 实时流与历史快照全部走 IO；Shizuku 未授权时如实置灰并给出原因。
 */
class LogcatViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication<Application>() as XToolboxApp).container
    val client: LogcatClient = container.logcatClient

    /** 实时流开关 */
    val running: StateFlow<Boolean> = client.running

    /** 已采集行（最新在前由 UI 决定渲染方向） */
    val lines: StateFlow<List<LogcatClient.LogLine>> = client.lines

    private val _buffer = MutableStateFlow("main")
    val buffer: StateFlow<String> = _buffer

    private val _minLevel = MutableStateFlow('V')
    val minLevel: StateFlow<Char> = _minLevel

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword

    private val _history = MutableStateFlow(LogcatClient.History(emptyList(), emptyList()))
    val history: StateFlow<LogcatClient.History> = _history

    private val _historyBusy = MutableStateFlow(false)
    val historyBusy: StateFlow<Boolean> = _historyBusy

    private var refreshJob: Job? = null

    fun setBuffer(b: String) {
        if (_buffer.value == b) return
        restartIfRunning(b, _minLevel.value, _keyword.value)
        _buffer.value = b
    }

    fun setMinLevel(l: Char) {
        if (_minLevel.value == l) return
        restartIfRunning(_buffer.value, l, _keyword.value)
        _minLevel.value = l
    }

    fun setKeyword(k: String) {
        _keyword.value = k
        // 关键字变更不重启流：客户端实时行过滤即时生效（仅影响后续行，历史行保留）
    }

    /** 过滤条件变更时若正在运行则重启流（logcat 参数变化需重启进程） */
    private fun restartIfRunning(b: String, l: Char, k: String) {
        if (running.value) {
            client.stop()
            client.start(b, l, k)
        }
    }

    fun start() {
        if (running.value) return
        client.start(_buffer.value, _minLevel.value, _keyword.value)
    }

    fun stop() = client.stop()
    fun clear() = client.clear()

    /** 刷新崩溃 / ANR 历史（节流：3s 内不重复） */
    fun refreshHistory() {
        if (_historyBusy.value) return
        _historyBusy.value = true
        viewModelScope.launch {
            _history.value = client.history()
            delay(3000) // 防抖：dropbox 快照成本高
            _historyBusy.value = false
        }
    }

    fun share() = client.shareAll()

    fun canRead(): Boolean = client.canRead()

    override fun onCleared() {
        client.release()
        super.onCleared()
    }
}
