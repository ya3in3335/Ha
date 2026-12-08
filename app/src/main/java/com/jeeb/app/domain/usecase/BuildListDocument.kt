package com.jeeb.app.domain.usecase

import com.jeeb.app.domain.model.Branch
import com.jeeb.app.domain.model.Item
import com.jeeb.app.domain.model.Priority

/** One numbered section of the formal order document ("01 - فرع المشروبات"). */
data class BranchSection(
    val number: Int,
    val branchId: String,
    val branchName: String,
    val items: List<Item>,
) {
    val doneCount: Int get() = items.count { it.status.isClosed }
}

data class ListDocument(
    val sections: List<BranchSection>,
    val totalItems: Int,
    val doneItems: Int,
) {
    val progress: Float get() = if (totalItems == 0) 0f else doneItems.toFloat() / totalItems
}

/**
 * Groups a list's items by branch, in the branch's configured order, numbering sections 01, 02 …
 * Items whose branch was deleted are collected under a trailing "بدون فرع" section.
 * Inside a section: urgent first, then important, then by creation time.
 */
object BuildListDocument {
    const val UNASSIGNED_NAME = "بدون فرع"

    operator fun invoke(items: List<Item>, branches: List<Branch>, listBranchIds: List<String> = emptyList()): ListDocument {
        val byBranch = items.groupBy { it.branchId }
        val known = branches.associateBy { it.id }
        val ordered = branches.sortedWith(compareBy({ it.order }, { it.name }))
            .filter { byBranch.containsKey(it.id) || it.id in listBranchIds }

        val itemComparator = compareBy<Item>(
            { when (it.priority) { Priority.URGENT -> 0; Priority.IMPORTANT -> 1; Priority.NORMAL -> 2 } },
            { it.createdAt },
        )
        val sections = mutableListOf<BranchSection>()
        ordered.forEach { b ->
            sections += BranchSection(sections.size + 1, b.id, b.name, byBranch[b.id].orEmpty().sortedWith(itemComparator))
        }
        val orphans = items.filter { it.branchId !in known }
        if (orphans.isNotEmpty()) {
            sections += BranchSection(sections.size + 1, "", UNASSIGNED_NAME, orphans.sortedWith(itemComparator))
        }
        return ListDocument(sections, items.size, items.count { it.status.isClosed })
    }
}
