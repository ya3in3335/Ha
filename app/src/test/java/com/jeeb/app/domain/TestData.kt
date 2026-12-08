package com.jeeb.app.domain

import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.ListStatus
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.model.ShoppingList

/** Test fixtures (clearly test-only data). */
object TestData {
    fun branch(id: String, name: String, order: Int) = Branch(id, "ws", name, "", order, "u1")

    fun item(
        id: String, name: String, qty: Double, unit: String, branch: String,
        status: ItemStatus = ItemStatus.NOT_ORDERED, priority: Priority = Priority.NORMAL, received: Double = 0.0, createdAt: Long = 0,
    ) = Item(id, "ws", "L1", name, "", qty, unit, branch, "", priority, status, received, "u1", createdAt, "u1", createdAt, null, null)

    fun list(notes: String = "يرجى إحضار جميع السلع المطلوبة.") = ShoppingList(
        "L1", "ws", "قائمة مشتريات الغد", "", notes, "u1", 0, 1_796_817_600_000, ListStatus.OPEN, false, listOf("b1", "b2", "b3"), 0,
    )

    val branches = listOf(branch("b2", "فرع المواد الغذائية", 1), branch("b1", "فرع المشروبات", 0), branch("b3", "فرع مواد التنظيف", 2))

    /** The exact example from the product spec (8 items in 3 branches). */
    val specItems = listOf(
        item("i1", "ماء معدني", 20.0, "حبة", "b1", createdAt = 1),
        item("i2", "عصير", 12.0, "حبة", "b1", createdAt = 2),
        item("i3", "مشروبات غازية", 10.0, "حبة", "b1", createdAt = 3),
        item("i4", "زيت", 5.0, "وحدة", "b2", createdAt = 4),
        item("i5", "سكر", 10.0, "كيلوغرام", "b2", createdAt = 5),
        item("i6", "قهوة", 4.0, "علبة", "b2", createdAt = 6),
        item("i7", "صابون", 8.0, "وحدة", "b3", createdAt = 7),
        item("i8", "منظف أرضيات", 3.0, "وحدة", "b3", createdAt = 8),
    )
}
