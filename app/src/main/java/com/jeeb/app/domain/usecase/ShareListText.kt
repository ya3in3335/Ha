package com.jeeb.app.domain.usecase

import com.jeeb.app.domain.model.Quantities
import com.jeeb.app.domain.model.ShoppingList
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plain-text rendering of the order document — for sharing on WhatsApp etc. */
object ShareListText {
    private const val RULE = "━━━━━━━━━━━━━━━━━━"

    fun build(list: ShoppingList, doc: ListDocument, creatorUsername: String?): String = buildString {
        val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
        appendLine(list.title)
        list.requiredDate?.let { appendLine("التاريخ: ${fmt.format(Date(it))}") }
        creatorUsername?.let { appendLine("أنشأها: @$it") }
        appendLine()
        appendLine(RULE)
        doc.sections.forEach { s ->
            appendLine()
            appendLine("%02d - %s".format(Locale.US, s.number, s.branchName))
            s.items.forEach { i ->
                append("• ${i.name}: ${Quantities.format(i.quantity)} ${i.unit} — ${i.status.shortAr}")
                if (i.receivedQuantity > 0 && i.remainingQuantity > 0) {
                    append(" (استُلم ${Quantities.format(i.receivedQuantity)}، المتبقي ${Quantities.format(i.remainingQuantity)})")
                }
                appendLine()
            }
        }
        appendLine()
        appendLine(RULE)
        appendLine()
        appendLine("إجمالي السلع: ${doc.totalItems}")
        if (list.notes.isNotBlank()) {
            appendLine()
            appendLine("ملاحظات:")
            appendLine(list.notes)
        }
    }.trimEnd()
}
