package com.jeeb.app.ui

import android.app.Application
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import com.jeeb.app.data.sync.WorkspaceAutoSelect
import com.jeeb.app.domain.repository.ItemDraft
import com.jeeb.app.ui.screens.items.EntryMode
import com.jeeb.app.ui.screens.items.ItemEditorViewModel
import com.jeeb.app.ui.screens.items.parseQuantity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ItemEntryTest {

    private class RecordingItems : com.jeeb.app.domain.repository.ItemRepository by FakeItems() {
        val added = mutableListOf<ItemDraft>()
        override suspend fun add(workspaceId: String, listId: String, draft: ItemDraft): String { added += draft; return "i${added.size}" }
    }

    private fun vm(items: RecordingItems = RecordingItems()) =
        ItemEditorViewModel(items, FakeBranches(), FakeLists(), SavedStateHandle(mapOf("ws" to "ws", "listId" to "L1")))

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun newItemsDefaultToTheBulkList() {
        val v = vm(); idle()
        assertEquals(EntryMode.BULK, v.ui.value.mode)
        assertEquals(1, v.ui.value.rows.size)
    }

    @Test fun typingInTheLastRowOpensANewOne() {
        val v = vm(); idle()
        v.updateRow(v.ui.value.rows.last().key) { it.copy(name = "سكر") }
        v.updateRow(v.ui.value.rows.last().key) { it.copy(name = "زيت", quantity = "٣") }
        assertEquals(listOf("سكر", "زيت", ""), v.ui.value.rows.map { it.name })
    }

    @Test fun bulkSaveAddsEveryFilledRowToTheChosenBranch() {
        val items = RecordingItems()
        val v = vm(items); idle()
        v.updateRow(v.ui.value.rows.last().key) { it.copy(name = "سكر", quantity = "2", unit = "كيس") }
        v.updateRow(v.ui.value.rows.last().key) { it.copy(name = "زيت", quantity = "٣") }
        v.update { it.copy(branchId = "b2") }
        v.saveBulk(); idle()
        assertEquals(listOf("سكر" to 2.0, "زيت" to 3.0), items.added.map { it.name to it.quantity })
        assertEquals("كيس", items.added[0].unit)
        assertTrue(items.added.all { it.branchId == "b2" })
    }

    @Test fun bulkSaveRejectsABadQuantityAndAddsNothing() {
        val items = RecordingItems()
        val v = vm(items); idle()
        v.updateRow(v.ui.value.rows.last().key) { it.copy(name = "سكر", quantity = "0") }
        v.saveBulk(); idle()
        assertTrue(items.added.isEmpty())
        assertTrue(v.ui.value.rows.first().quantityError)
    }

    @Test fun quantitiesAcceptArabicDigits() {
        assertEquals(12.5, parseQuantity("١٢٫٥")!!, 0.0)
        assertEquals(3.0, parseQuantity(" 3 ")!!, 0.0)
        assertNull(parseQuantity("0"))
        assertNull(parseQuantity("abc"))
    }

    @Test fun workspaceIsOpenedAutomaticallyOnlyWhenThereIsOne() {
        assertEquals("a", WorkspaceAutoSelect.decide(null, listOf("a"))?.workspaceId)
        assertNull(WorkspaceAutoSelect.decide(null, listOf("a", "b")))            // picker
        assertNull(WorkspaceAutoSelect.decide(null, emptyList()))                 // create / join
        assertNull(WorkspaceAutoSelect.decide("b", listOf("a", "b")))             // keep current
        val removed = WorkspaceAutoSelect.decide("x", listOf("a", "b"))
        assertTrue(removed != null && removed.workspaceId == null)                // back to picker
        assertEquals("a", WorkspaceAutoSelect.decide("x", listOf("a"))?.workspaceId)
    }
}
