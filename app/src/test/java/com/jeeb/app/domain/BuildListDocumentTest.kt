package com.jeeb.app.domain

import com.google.common.truth.Truth.assertThat
import com.jeeb.app.domain.model.ItemStatus
import com.jeeb.app.domain.model.Priority
import com.jeeb.app.domain.usecase.BuildListDocument
import com.jeeb.app.domain.usecase.ShareListText
import org.junit.Test

class BuildListDocumentTest {
    @Test fun `groups items by branch in configured order with numbering`() {
        val doc = BuildListDocument(TestData.specItems, TestData.branches)
        assertThat(doc.sections.map { it.number to it.branchName }).containsExactly(
            1 to "فرع المشروبات", 2 to "فرع المواد الغذائية", 3 to "فرع مواد التنظيف",
        ).inOrder()
        assertThat(doc.sections[0].items.map { it.name }).containsExactly("ماء معدني", "عصير", "مشروبات غازية").inOrder()
        assertThat(doc.totalItems).isEqualTo(8)
    }

    @Test fun `urgent items float to the top of their section`() {
        val items = TestData.specItems.toMutableList()
        items[2] = items[2].copy(priority = Priority.URGENT)
        val doc = BuildListDocument(items, TestData.branches)
        assertThat(doc.sections[0].items.first().name).isEqualTo("مشروبات غازية")
    }

    @Test fun `items of deleted branches go to a trailing unassigned section`() {
        val items = TestData.specItems + TestData.item("x", "خبز", 2.0, "كيس", "deleted-branch")
        val doc = BuildListDocument(items, TestData.branches)
        assertThat(doc.sections.last().branchName).isEqualTo(BuildListDocument.UNASSIGNED_NAME)
        assertThat(doc.sections.last().number).isEqualTo(4)
    }

    @Test fun `progress counts closed items`() {
        val items = TestData.specItems.mapIndexed { i, it -> if (i < 2) it.copy(status = ItemStatus.RECEIVED) else it }
        val doc = BuildListDocument(items, TestData.branches)
        assertThat(doc.doneItems).isEqualTo(2)
        assertThat(doc.sections[0].doneCount).isEqualTo(2)
    }

    @Test fun `share text follows the formal order document layout`() {
        val doc = BuildListDocument(TestData.specItems, TestData.branches)
        val text = ShareListText.build(TestData.list(), doc, "ahmed_store")
        assertThat(text).contains("قائمة مشتريات الغد")
        assertThat(text).contains("أنشأها: @ahmed_store")
        assertThat(text).contains("01 - فرع المشروبات")
        assertThat(text).contains("03 - فرع مواد التنظيف")
        assertThat(text).contains("إجمالي السلع: 8")
        assertThat(text).contains("يرجى إحضار جميع السلع المطلوبة.")
    }
}
