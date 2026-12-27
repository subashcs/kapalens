package com.kapalens.app.export

import com.kapalens.app.model.EditDoc

data class ExportReport(val saved: List<String>, val failed: List<String>, val cancelled: Boolean)

fun <T> exportBatch(
    docs: List<EditDoc>,
    cancelled: () -> Boolean,
    render: (EditDoc) -> T,
    write: (EditDoc, Int, T) -> Unit,
    progress: (Int, Int) -> Unit,
): ExportReport {
    val saved = mutableListOf<String>()
    val failed = mutableListOf<String>()
    docs.forEachIndexed { index, doc ->
        if (cancelled()) return ExportReport(saved, failed, true)
        progress(index + 1, docs.size)
        val name = doc.photo ?: run {
            failed += ""
            return@forEachIndexed
        }
        try {
            write(doc, index + 1, render(doc))
            saved += name
        } catch (_: Exception) {
            failed += name
        }
    }
    return ExportReport(saved, failed, cancelled())
}
