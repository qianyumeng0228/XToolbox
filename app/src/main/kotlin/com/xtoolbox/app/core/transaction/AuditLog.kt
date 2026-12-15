package com.xtoolbox.app.core.transaction

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 操作审计（技术规范 §5.5 AuditLog）。
 * 每次写操作写入一条记录；UI「最近操作」据此提供回看。内存环形缓冲，上限 [MAX_ENTRIES]。
 */
class AuditLog {

    data class Entry(
        val id: Long,
        val time: String,
        val moduleId: String,
        val action: String,
        val originalValue: String,
        val targetValue: String,
        val outcome: Outcome,
        val dangerLevel: Int,
    )

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    private var nextId = 1L

    /** 记录一次写操作（outcome 为最终结果） */
    fun record(context: WriteContext, outcome: Outcome) {
        val entry = Entry(
            id = nextId++,
            time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(Date()),
            moduleId = context.moduleId,
            action = context.action,
            originalValue = context.originalValue,
            targetValue = context.targetValue,
            outcome = outcome,
            dangerLevel = context.dangerLevel,
        )
        _entries.value = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
    }

    fun clear() {
        _entries.value = emptyList()
    }

    companion object {
        const val MAX_ENTRIES = 50
    }
}
