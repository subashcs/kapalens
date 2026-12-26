package com.kapalens.app.model

class BatchHistory(private val limit: Int = 50) {
    private val past = ArrayDeque<Batch>()
    private val future = ArrayDeque<Batch>()

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun checkpoint(current: Batch) {
        if (past.lastOrNull() != current) past.addLast(current)
        if (past.size > limit) past.removeFirst()
        future.clear()
    }

    fun undo(current: Batch): Batch? {
        while (past.isNotEmpty()) {
            val next = past.removeLast()
            if (next != current) {
                future.addLast(current)
                return next
            }
        }
        return null
    }

    fun redo(current: Batch): Batch? {
        while (future.isNotEmpty()) {
            val next = future.removeLast()
            if (next != current) {
                past.addLast(current)
                return next
            }
        }
        return null
    }

    fun clear() {
        past.clear()
        future.clear()
    }
}
